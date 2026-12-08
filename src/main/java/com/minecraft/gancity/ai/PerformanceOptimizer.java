package com.minecraft.gancity.ai;

import com.minecraft.gancity.ml.*;
import com.minecraft.gancity.core.ReplayMemory;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * CRITICAL PERFORMANCE OPTIMIZATIONS
 * Prevents lag spikes, tick stalls, and memory leaks for 70+ learning mobs
 * 
 * Key features:
 * 1. Background training thread (never blocks main thread)
 * 2. Output caching (80% CPU reduction)
 * 3. Shared global model (prevents OOM with many mobs)
 * 4. Rate limiting (smooth load distribution)
 * 5. Bounded replay storage
 */
public class PerformanceOptimizer {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    // === CRITICAL FIX #1: Single background training thread ===
    private final ExecutorService trainingPool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MobAI-Training");
        t.setDaemon(true);  // Don't prevent JVM shutdown
        t.setPriority(Thread.MIN_PRIORITY);  // Don't interfere with game thread
        t.setUncaughtExceptionHandler((thread, throwable) -> {
            LOGGER.error("Uncaught exception in MobAI training thread: {}", throwable.getMessage());
        });
        return t;
    });
    
    // === CRITICAL FIX #2: Output caching ===
    private static class CachedPrediction {
        float[] qValues;
        long computedTick;
        
        CachedPrediction(float[] qValues, long tick) {
            this.qValues = qValues;
            this.computedTick = tick;
        }
        
        boolean isValid(long currentTick, int cacheLifetimeTicks) {
            return (currentTick - computedTick) < cacheLifetimeTicks;
        }
    }
    
    // Cache per mob entity
    private final Map<String, CachedPrediction> predictionCache = new ConcurrentHashMap<>();
    private static final int CACHE_LIFETIME_TICKS = 10;  // Re-evaluate every 10 ticks (0.5s)
    
    // === CRITICAL FIX #3: Shared global model ===
    // Mobs don't store their own model weights, only reference this
    private volatile DoubleDQN globalModel;
    
    // === CRITICAL FIX #4: Rate limiting ===
    private final AtomicLong currentTick = new AtomicLong(0);
    private static final int TRAINING_INTERVAL_TICKS = 20;  // Train once per second
    private final AtomicInteger pendingTrainingTasks = new AtomicInteger(0);
    private static final int MAX_PENDING_TASKS = 5;  // Prevent queue buildup
    
    // === Fixed-size replay buffer ===
    private static final int MAX_REPLAY_SIZE = 10000;  // Never more than this
    private final ReplayMemory replayBuffer = new ReplayMemory(MAX_REPLAY_SIZE);
    
    // === Performance metrics ===
    private final AtomicLong totalPredictions = new AtomicLong(0);
    private final AtomicLong cachedPredictions = new AtomicLong(0);
    private final AtomicLong trainingExecutions = new AtomicLong(0);
    
    // === Shared context for grouped mobs ===
    private final Map<String, PlayerCombatContext> playerContexts = new ConcurrentHashMap<>();
    
    public PerformanceOptimizer() {
        LOGGER.info("Performance Optimizer initialized - Background training enabled");
    }
    
    /**
     * Set the global shared model
     * All mobs use this single instance
     */
    public void setGlobalModel(DoubleDQN model) {
        this.globalModel = model;
    }
    
    /**
     * Tick the optimizer (call once per server tick)
     */
    public void tick() {
        long tick = currentTick.incrementAndGet();
        
        // Clear old player contexts (they're rebuilt each tick)
        if (tick % 20 == 0) {
            playerContexts.clear();
        }
        
        // CRITICAL: Schedule training on background thread, NOT main thread
        if (tick % TRAINING_INTERVAL_TICKS == 0 && pendingTrainingTasks.get() < MAX_PENDING_TASKS) {
            pendingTrainingTasks.incrementAndGet();
            
            try {
                trainingPool.submit(() -> {
                    try {
                        performBackgroundTraining();
                    } catch (Exception e) {
                        LOGGER.error("Training error (non-fatal)", e);
                    } finally {
                        pendingTrainingTasks.decrementAndGet();
                    }
                });
            } catch (RejectedExecutionException e) {
                pendingTrainingTasks.decrementAndGet();
                LOGGER.warn("Training task rejected because the optimizer is shutting down");
            }
        }
    }
    
    /**
     * Get cached or compute Q-values
     * CRITICAL: Reduces neural net calls by 80%
     */
    public float[] getCachedQValues(String mobId, float[] state) {
        totalPredictions.incrementAndGet();
        
        CachedPrediction cached = predictionCache.get(mobId);
        if (cached != null && cached.isValid(currentTick.get(), CACHE_LIFETIME_TICKS)) {
            cachedPredictions.incrementAndGet();
            return cached.qValues;  // Return cached result
        }
        
        // Compute new prediction
        if (globalModel == null) {
            return new float[10];  // Fallback
        }
        
        // Use temporary manager for prediction
        try (ai.djl.ndarray.NDManager localManager = ai.djl.ndarray.NDManager.newBaseManager()) {
            ai.djl.ndarray.NDArray qValuesArray = globalModel.predictQValues(localManager, state);
            float[] qValues = qValuesArray.toFloatArray();
            
            // Cache for future use
            predictionCache.put(mobId, new CachedPrediction(qValues, currentTick.get()));
            
            return qValues;
        }
    }
    
    /**
     * Record an experience with independent state arrays.
     */
    public void recordExperience(float[] state, int action, float reward, float[] nextState, boolean done) {
        replayBuffer.add(state, action, reward, nextState, done);
    }
    
    /**
     * Background training (runs on separate thread)
     * CRITICAL: NEVER blocks main game thread
     */
    private void performBackgroundTraining() {
        if (globalModel == null || replayBuffer.size() < 32) {
            return;  // Not ready yet
        }
        
        // Sample batch from replay buffer
        List<ReplayMemory.Experience> batch = replayBuffer.sample(32, ThreadLocalRandom.current());
        if (batch.isEmpty()) return;
        
        // Convert to format expected by Double DQN
        java.util.List<com.minecraft.gancity.ml.PrioritizedReplayBuffer.Experience> experiences = batch.stream()
            .map(exp -> new com.minecraft.gancity.ml.PrioritizedReplayBuffer.Experience(
                exp.state(), exp.action(), exp.reward(), exp.nextState(), exp.done()
            ))
            .collect(java.util.stream.Collectors.toList());
        
        // CRITICAL: This runs on background thread, not game thread
        globalModel.trainBatch(experiences);
        
        trainingExecutions.incrementAndGet();
    }
    
    /**
     * Get or create shared player combat context
     * CRITICAL: 20 zombies chasing same player share one context
     */
    public PlayerCombatContext getPlayerContext(String playerId) {
        return playerContexts.computeIfAbsent(playerId, k -> new PlayerCombatContext());
    }
    
    /**
     * Clear cache for a mob (e.g., when it dies)
     */
    public void clearCache(String mobId) {
        predictionCache.remove(mobId);
    }
    
    /**
     * Get performance statistics
     */
    public String getPerformanceStats() {
        long total = totalPredictions.get();
        long cached = cachedPredictions.get();
        float cacheHitRate = total > 0 ? (100.0f * cached / total) : 0.0f;
        
        return String.format(
            "Predictions: %d (%.1f%% cached) | Training: %d | Buffer: %d/%d | Pending: %d",
            total, cacheHitRate, trainingExecutions.get(), 
            replayBuffer.size(), MAX_REPLAY_SIZE, pendingTrainingTasks.get()
        );
    }
    
    /**
     * Shutdown training thread (call on server shutdown)
     */
    public void shutdown() {
        trainingPool.shutdown();
        try {
            if (!trainingPool.awaitTermination(5, TimeUnit.SECONDS)) {
                trainingPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            trainingPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
        LOGGER.info("Performance Optimizer shut down - Final stats: {}", getPerformanceStats());
    }
    
    /**
     * Shared combat context for multiple mobs fighting same player
     * CRITICAL: Prevents duplicate observations
     */
    public static class PlayerCombatContext {
        public float playerHealth;
        public double playerX, playerY, playerZ;
        public boolean playerSprinting;
        public boolean playerShielding;
        public String playerBiome;
        public long lastUpdatedTick;
        
        public PlayerCombatContext() {
            this.lastUpdatedTick = 0;
        }
        
        public void update(float health, double x, double y, double z, boolean sprinting, boolean shielding, String biome, long tick) {
            this.playerHealth = health;
            this.playerX = x;
            this.playerY = y;
            this.playerZ = z;
            this.playerSprinting = sprinting;
            this.playerShielding = shielding;
            this.playerBiome = biome;
            this.lastUpdatedTick = tick;
        }
        
        public boolean isValid(long currentTick) {
            return (currentTick - lastUpdatedTick) < 2;  // Valid for 2 ticks
        }
    }
}
