package com.minecraft.gancity.ml;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Persistent, bounded genetic populations for individual mob species. */
public final class GeneticBehaviorEvolution {
    private static final int POPULATION_SIZE = 20;
    private static final int ELITE_SIZE = 4;
    private static final int IMMIGRANTS_PER_GENERATION = 2;
    private static final int COMBATS_PER_GENERATION = 50;
    private static final float DEFAULT_MUTATION_RATE = 0.15f;
    private static final String[] ACTIONS = {
            "straight_charge", "circle_strafe", "kite_backward", "retreat", "ambush",
            "group_rush", "find_cover", "strafe_shoot", "leap_attack", "fake_retreat"
    };

    private final Map<String, SpeciesPopulation> populations = new HashMap<>();
    private final Map<String, float[]> federatedGenes = new HashMap<>();
    private final Random random;
    private float mutationRate = DEFAULT_MUTATION_RATE;
    private float crossoverRate = 1.0f;

    public GeneticBehaviorEvolution() {
        this(new Random());
    }

    GeneticBehaviorEvolution(Random random) {
        this.random = java.util.Objects.requireNonNull(random);
    }

    public synchronized void setEvolutionRates(float mutationRate, float crossoverRate) {
        if (!Float.isFinite(mutationRate) || mutationRate < 0.0f || mutationRate > 1.0f
                || !Float.isFinite(crossoverRate) || crossoverRate < 0.0f || crossoverRate > 1.0f) {
            throw new IllegalArgumentException("Genetic rates must be between 0 and 1");
        }
        this.mutationRate = mutationRate;
        this.crossoverRate = crossoverRate;
    }

    public synchronized BehaviorGenome selectGenome() {
        return createGenome("unknown");
    }

    public synchronized BehaviorGenome createGenome(String species) {
        SpeciesPopulation population = populationFor(species);
        if (population.genomes.isEmpty()) {
            BehaviorGenome founder = new BehaviorGenome(species, population.generation, null, null, random);
            applyFederatedInfluence(founder);
            addGenome(population, founder);
            return founder;
        }

        BehaviorGenome firstParent = selectParent(population, null);
        BehaviorGenome secondParent = selectParent(population, firstParent);
        BehaviorGenome offspring = crossover(firstParent, secondParent, population);
        mutate(offspring);
        applyFederatedInfluence(offspring);
        addGenome(population, offspring);
        return offspring;
    }

    private void applyFederatedInfluence(BehaviorGenome offspring) {
        float[] shared = federatedGenes.get(offspring.species);
        if (shared != null && random.nextFloat() < 0.25f) {
            offspring.aggression = blend(offspring.aggression, shared[0]);
            offspring.caution = blend(offspring.caution, shared[1]);
            offspring.teamwork = blend(offspring.teamwork, shared[2]);
            for (int i = 0; i < ACTIONS.length; i++) {
                offspring.actionWeights.put(ACTIONS[i], blend(offspring.actionWeights.get(ACTIONS[i]), shared[i + 3]));
            }
        }
    }

    private static float blend(float local, float global) {
        return local * 0.8f + global * 0.2f;
    }

    /** Export averages of locally evaluated genomes, without individual identifiers. */
    public synchronized JsonObject exportFederatedProfiles() {
        JsonObject profiles = new JsonObject();
        populations.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            if (profiles.size() >= 32 || !entry.getKey().matches("[a-z0-9_.:-]{1,128}")
                    || entry.getKey().equals("constructor") || entry.getKey().equals("__proto__")
                    || entry.getKey().equals("prototype")) return;
            List<BehaviorGenome> evaluated = entry.getValue().genomes.stream()
                    .filter(genome -> genome.combatCount > 0).toList();
            int samples = evaluated.stream().mapToInt(genome -> Math.min(1000, genome.combatCount))
                    .reduce(0, (a, b) -> Math.min(1000, a + b));
            if (samples < 3) return;
            float[] sum = new float[ACTIONS.length + 3];
            for (BehaviorGenome genome : evaluated) {
                sum[0] += genome.aggression;
                sum[1] += genome.caution;
                sum[2] += genome.teamwork;
                for (int i = 0; i < ACTIONS.length; i++) sum[i + 3] += genome.actionWeights.getOrDefault(ACTIONS[i], 1.0f);
            }
            JsonObject genes = new JsonObject();
            genes.addProperty("aggression", sum[0] / evaluated.size());
            genes.addProperty("caution", sum[1] / evaluated.size());
            genes.addProperty("teamwork", sum[2] / evaluated.size());
            for (int i = 0; i < ACTIONS.length; i++) genes.addProperty(ACTIONS[i], sum[i + 3] / evaluated.size());
            JsonObject profile = new JsonObject();
            profile.addProperty("samples", samples);
            profile.add("genes", genes);
            profiles.add(entry.getKey(), profile);
        });
        return profiles;
    }

    /** Replace the transient remote influence only after validating the entire response. */
    public synchronized void importFederatedProfiles(JsonObject response) {
        if (!response.has("version") || !response.get("version").isJsonPrimitive()
                || response.get("version").getAsInt() != 1 || !response.has("profiles")
                || !response.get("profiles").isJsonObject()) throw new IllegalArgumentException("Invalid genetics response");
        JsonObject profiles = response.getAsJsonObject("profiles");
        if (profiles.size() > 4096) throw new IllegalArgumentException("Too many genetic profiles");
        Map<String, float[]> validated = new HashMap<>();
        String[] names = new String[ACTIONS.length + 3];
        names[0] = "aggression"; names[1] = "caution"; names[2] = "teamwork";
        System.arraycopy(ACTIONS, 0, names, 3, ACTIONS.length);
        for (Map.Entry<String, JsonElement> entry : profiles.entrySet()) {
            if (!entry.getKey().matches("[a-z0-9_.:-]{1,128}")
                    || entry.getKey().equals("constructor") || entry.getKey().equals("__proto__")
                    || entry.getKey().equals("prototype")) throw new IllegalArgumentException("Invalid profile identifier");
            if (!entry.getValue().isJsonObject()) throw new IllegalArgumentException("Invalid genetic profile");
            JsonObject value = entry.getValue().getAsJsonObject();
            if (!value.has("contributors") || value.get("contributors").getAsInt() < 2
                    || !value.has("genes") || !value.get("genes").isJsonObject()) {
                throw new IllegalArgumentException("Invalid genetic contributors");
            }
            JsonObject genes = value.getAsJsonObject("genes");
            if (genes.size() != names.length) throw new IllegalArgumentException("Invalid genetic fields");
            float[] values = new float[names.length];
            for (int i = 0; i < names.length; i++) {
                JsonElement gene = genes.get(names[i]);
                if (gene == null || !gene.isJsonPrimitive() || !gene.getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("Missing genetic value");
                }
                values[i] = gene.getAsFloat();
                if (!Float.isFinite(values[i]) || values[i] < 0 || values[i] > 2) {
                    throw new IllegalArgumentException("Out-of-range genetic value");
                }
            }
            if (validated.size() < 128) validated.put(entry.getKey(), values);
        }
        federatedGenes.clear();
        federatedGenes.putAll(validated);
    }

    public synchronized BehaviorGenome restoreGenome(String species, CompoundTag savedGenome) {
        BehaviorGenome genome = BehaviorGenome.fromTag(savedGenome);
        if (genome != null && normalizeSpecies(species).equals(genome.species)) {
            return genome;
        }
        return createGenome(species);
    }

    public synchronized void recordCombat(
            BehaviorGenome genome, boolean victory, float damageDealt, float damageTaken) {
        if (genome == null || !Float.isFinite(damageDealt) || !Float.isFinite(damageTaken)) return;
        double fitness = genome.fitness + (victory ? 10.0d : 0.0d) + damageDealt * 2.0d - damageTaken;
        genome.fitness = (float) Math.max(-1_000_000.0d, Math.min(1_000_000.0d, fitness));
        if (genome.combatCount < Integer.MAX_VALUE) genome.combatCount++;

        SpeciesPopulation population = populationFor(genome.species);
        replaceGenome(population, genome);
        population.combats++;
        if (population.combats >= COMBATS_PER_GENERATION) {
            evolve(population);
        }
    }

    public synchronized int getGenerationNumber() {
        return populations.values().stream().mapToInt(population -> population.generation).max().orElse(0);
    }

    public synchronized int getPopulationSize(String species) {
        return populationFor(species).genomes.size();
    }

    public synchronized int getGenerationNumber(String species) {
        return populationFor(species).generation;
    }

    public synchronized float getBestFitness() {
        return populations.values().stream()
                .flatMap(population -> population.genomes.stream())
                .map(BehaviorGenome::averageFitness)
                .max(Float::compare)
                .orElse(0.0f);
    }

    public synchronized CompoundTag save() {
        CompoundTag root = new CompoundTag();
        ListTag speciesTags = new ListTag();
        for (Map.Entry<String, SpeciesPopulation> entry : populations.entrySet()) {
            CompoundTag speciesTag = new CompoundTag();
            SpeciesPopulation population = entry.getValue();
            speciesTag.putString("Species", entry.getKey());
            speciesTag.putInt("Generation", population.generation);
            speciesTag.putInt("Combats", population.combats);
            ListTag genomes = new ListTag();
            for (BehaviorGenome genome : population.genomes) genomes.add(genome.toTag());
            speciesTag.put("Genomes", genomes);
            speciesTags.add(speciesTag);
        }
        root.put("Species", speciesTags);
        return root;
    }

    public static GeneticBehaviorEvolution load(CompoundTag root) {
        GeneticBehaviorEvolution evolution = new GeneticBehaviorEvolution();
        ListTag speciesTags = root.getList("Species", Tag.TAG_COMPOUND);
        for (int i = 0; i < speciesTags.size(); i++) {
            CompoundTag speciesTag = speciesTags.getCompound(i);
            String species = normalizeSpecies(speciesTag.getString("Species"));
            if (species.isEmpty()) continue;
            SpeciesPopulation population = evolution.populationFor(species);
            population.generation = Math.max(0, speciesTag.getInt("Generation"));
            population.combats = Math.max(0, speciesTag.getInt("Combats")) % COMBATS_PER_GENERATION;
            ListTag genomes = speciesTag.getList("Genomes", Tag.TAG_COMPOUND);
            for (int j = 0; j < genomes.size() && population.genomes.size() < POPULATION_SIZE; j++) {
                BehaviorGenome genome = BehaviorGenome.fromTag(genomes.getCompound(j));
                if (genome != null && species.equals(genome.species)) population.genomes.add(genome);
            }
        }
        return evolution;
    }

    private SpeciesPopulation populationFor(String species) {
        return populations.computeIfAbsent(normalizeSpecies(species), ignored -> new SpeciesPopulation());
    }

    private static String normalizeSpecies(String species) {
        if (species == null || species.isBlank()) return "unknown";
        return species.toLowerCase(java.util.Locale.ROOT);
    }

    private BehaviorGenome selectParent(SpeciesPopulation population, BehaviorGenome excluded) {
        int excludedIndex = population.genomes.size() > 1 ? population.genomes.indexOf(excluded) : -1;
        int candidates = population.genomes.size() - (excludedIndex >= 0 ? 1 : 0);
        BehaviorGenome best = randomParent(population, excludedIndex, candidates);
        for (int i = 0; i < 2; i++) {
            BehaviorGenome candidate = randomParent(population, excludedIndex, candidates);
            if (candidate.averageFitness() > best.averageFitness()) best = candidate;
        }
        return best;
    }

    private BehaviorGenome randomParent(SpeciesPopulation population, int excludedIndex, int candidates) {
        int index = random.nextInt(candidates);
        if (excludedIndex >= 0 && index >= excludedIndex) index++;
        return population.genomes.get(index);
    }

    private BehaviorGenome crossover(
            BehaviorGenome first, BehaviorGenome second, SpeciesPopulation population) {
        boolean combine = crossoverRate >= 1.0f
                || (crossoverRate > 0.0f && random.nextFloat() < crossoverRate);
        BehaviorGenome child = new BehaviorGenome(
                first.species, population.generation, first.id, combine ? second.id : null, random);
        for (String action : ACTIONS) {
            child.actionWeights.put(action, !combine || random.nextBoolean()
                    ? first.actionWeights.getOrDefault(action, 1.0f)
                    : second.actionWeights.getOrDefault(action, 1.0f));
        }
        child.aggression = !combine || random.nextBoolean() ? first.aggression : second.aggression;
        child.caution = !combine || random.nextBoolean() ? first.caution : second.caution;
        child.teamwork = !combine || random.nextBoolean() ? first.teamwork : second.teamwork;
        return child;
    }

    private void mutate(BehaviorGenome genome) {
        for (String action : ACTIONS) {
            if (random.nextFloat() < mutationRate) {
                float current = genome.actionWeights.getOrDefault(action, 1.0f);
                genome.actionWeights.put(action, clamp(current + random.nextFloat() * 0.4f - 0.2f));
            }
        }
        if (random.nextFloat() < mutationRate) genome.aggression = clamp(genome.aggression + mutationDelta());
        if (random.nextFloat() < mutationRate) genome.caution = clamp(genome.caution + mutationDelta());
        if (random.nextFloat() < mutationRate) genome.teamwork = clamp(genome.teamwork + mutationDelta());
    }

    private float mutationDelta() {
        return random.nextFloat() * 0.4f - 0.2f;
    }

    private static float clamp(float value) {
        return Math.max(0.0f, Math.min(2.0f, value));
    }

    private void addGenome(SpeciesPopulation population, BehaviorGenome genome) {
        if (population.genomes.stream().noneMatch(existing -> existing.id.equals(genome.id))) {
            population.genomes.add(genome);
        }
        trimPopulation(population);
    }

    private void replaceGenome(SpeciesPopulation population, BehaviorGenome genome) {
        for (int i = 0; i < population.genomes.size(); i++) {
            if (population.genomes.get(i).id.equals(genome.id)) {
                population.genomes.set(i, genome);
                return;
            }
        }
        addGenome(population, genome);
    }

    private void trimPopulation(SpeciesPopulation population) {
        population.genomes.sort(Comparator.comparing(BehaviorGenome::averageFitness).reversed());
        while (population.genomes.size() > POPULATION_SIZE) {
            population.genomes.remove(population.genomes.size() - 1);
        }
    }

    private void evolve(SpeciesPopulation population) {
        trimPopulation(population);
        if (population.genomes.isEmpty()) {
            population.combats = 0;
            return;
        }
        List<BehaviorGenome> parents = new ArrayList<>(population.genomes);
        List<BehaviorGenome> nextGeneration = new ArrayList<>(POPULATION_SIZE);
        int eliteCount = Math.min(ELITE_SIZE, parents.size());
        for (int i = 0; i < eliteCount; i++) {
            nextGeneration.add(parents.get(i).asElite(population.generation + 1));
        }
        population.generation++;
        while (nextGeneration.size() < POPULATION_SIZE - IMMIGRANTS_PER_GENERATION) {
            BehaviorGenome first = selectParent(population, null);
            BehaviorGenome second = selectParent(population, first);
            BehaviorGenome child = crossover(first, second, population);
            child.generation = population.generation;
            mutate(child);
            nextGeneration.add(child);
        }
        while (nextGeneration.size() < POPULATION_SIZE) {
            BehaviorGenome immigrant = new BehaviorGenome(
                    parents.get(0).species, population.generation, null, null, random);
            applyFederatedInfluence(immigrant);
            nextGeneration.add(immigrant);
        }
        population.genomes.clear();
        population.genomes.addAll(nextGeneration);
        population.combats = 0;
    }

    private static final class SpeciesPopulation {
        private final List<BehaviorGenome> genomes = new ArrayList<>();
        private int generation;
        private int combats;
    }

    /** A mob's persistent genome, including stable identity and parent lineage. */
    public static final class BehaviorGenome {
        public final Map<String, Float> actionWeights = new HashMap<>();
        public final String id;
        public final String species;
        public final String parentA;
        public final String parentB;
        public int generation;
        public float aggression;
        public float caution;
        public float teamwork;
        public float fitness;
        public int combatCount;

        private BehaviorGenome(
                String species, int generation, String parentA, String parentB, Random random) {
            this(UUID.randomUUID().toString(), species, generation, parentA, parentB);
            for (String action : ACTIONS) actionWeights.put(action, random.nextFloat() * 2.0f);
            aggression = random.nextFloat() * 2.0f;
            caution = random.nextFloat() * 2.0f;
            teamwork = random.nextFloat() * 2.0f;
        }

        private BehaviorGenome(
                String id, String species, int generation, String parentA, String parentB) {
            this.id = id;
            this.species = normalizeSpecies(species);
            this.generation = generation;
            this.parentA = parentA;
            this.parentB = parentB;
        }

        public float averageFitness() {
            return fitness / Math.max(1, combatCount);
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Id", id);
            tag.putString("Species", species);
            tag.putInt("Generation", generation);
            tag.putString("ParentA", parentA == null ? "" : parentA);
            tag.putString("ParentB", parentB == null ? "" : parentB);
            tag.putFloat("Aggression", aggression);
            tag.putFloat("Caution", caution);
            tag.putFloat("Teamwork", teamwork);
            tag.putFloat("Fitness", fitness);
            tag.putInt("CombatCount", combatCount);
            CompoundTag weights = new CompoundTag();
            actionWeights.forEach((action, weight) -> weights.putFloat(action, weight));
            tag.put("ActionWeights", weights);
            return tag;
        }

        public static BehaviorGenome fromTag(CompoundTag tag) {
            if (tag == null || !tag.contains("Id", Tag.TAG_STRING)
                    || !tag.contains("Species", Tag.TAG_STRING)) return null;
            String id = tag.getString("Id");
            String species = normalizeSpecies(tag.getString("Species"));
            try {
                UUID.fromString(id);
            } catch (IllegalArgumentException exception) {
                return null;
            }
            BehaviorGenome genome = new BehaviorGenome(
                    id, species, Math.max(0, tag.getInt("Generation")),
                    nonEmpty(tag.getString("ParentA")), nonEmpty(tag.getString("ParentB")));
            genome.aggression = validTrait(tag.getFloat("Aggression"));
            genome.caution = validTrait(tag.getFloat("Caution"));
            genome.teamwork = validTrait(tag.getFloat("Teamwork"));
            genome.fitness = Float.isFinite(tag.getFloat("Fitness")) ? tag.getFloat("Fitness") : 0.0f;
            genome.combatCount = Math.max(0, tag.getInt("CombatCount"));
            CompoundTag weights = tag.getCompound("ActionWeights");
            for (String action : ACTIONS) {
                float weight = weights.contains(action, Tag.TAG_FLOAT) ? weights.getFloat(action) : 1.0f;
                genome.actionWeights.put(action, validTrait(weight));
            }
            return genome;
        }

        private BehaviorGenome asElite(int nextGeneration) {
            BehaviorGenome elite = new BehaviorGenome(id, species, nextGeneration, parentA, parentB);
            elite.actionWeights.putAll(actionWeights);
            elite.aggression = aggression;
            elite.caution = caution;
            elite.teamwork = teamwork;
            elite.fitness = fitness;
            elite.combatCount = combatCount;
            return elite;
        }

        private static float validTrait(float value) {
            return Float.isFinite(value) ? clamp(value) : 1.0f;
        }

        private static String nonEmpty(String value) {
            return value == null || value.isBlank() ? null : value;
        }
    }

    /** Per-world SavedData stores species pools across server restarts. */
    public static final class SavedPopulation extends SavedData {
        private static final String DATA_NAME = "adaptivemobai_genetics";
        private GeneticBehaviorEvolution evolution;

        public static SavedPopulation get(ServerLevel level) {
            return level.getServer().overworld().getDataStorage().computeIfAbsent(
                    SavedPopulation::load, SavedPopulation::new, DATA_NAME);
        }

        public static SavedPopulation load(CompoundTag tag) {
            SavedPopulation data = new SavedPopulation();
            data.evolution = GeneticBehaviorEvolution.load(tag);
            return data;
        }

        public GeneticBehaviorEvolution evolution() {
            if (evolution == null) evolution = new GeneticBehaviorEvolution();
            return evolution;
        }

        public void markUpdated() {
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.merge(evolution().save());
            return tag;
        }
    }
}
