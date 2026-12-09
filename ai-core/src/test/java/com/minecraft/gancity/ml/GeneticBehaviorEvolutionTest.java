package com.minecraft.gancity.ml;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class GeneticBehaviorEvolutionTest {
    @Test
    void genomeSerializationPreservesIdentityTraitsAndLineage() {
        GeneticBehaviorEvolution evolution = new GeneticBehaviorEvolution();
        GeneticBehaviorEvolution.BehaviorGenome parent = evolution.createGenome("minecraft:zombie");
        GeneticBehaviorEvolution.BehaviorGenome child = evolution.createGenome("minecraft:zombie");
        child.aggression = 1.7f;
        child.actionWeights.put("retreat", 0.35f);

        GeneticBehaviorEvolution.BehaviorGenome restored =
                GeneticBehaviorEvolution.BehaviorGenome.fromTag(child.toTag());

        assertNotNull(restored);
        assertEquals(child.id, restored.id);
        assertEquals(child.species, restored.species);
        assertEquals(1.7f, restored.aggression, 0.0001f);
        assertEquals(0.35f, restored.actionWeights.get("retreat"), 0.0001f);
        assertTrue(child.parentA.equals(parent.id) || child.parentB.equals(parent.id));
    }

    @Test
    void persistedSpeciesPoolRemainsBoundedAndContinuesItsLineage() {
        GeneticBehaviorEvolution evolution = new GeneticBehaviorEvolution();
        GeneticBehaviorEvolution.BehaviorGenome latest = null;
        for (int i = 0; i < 30; i++) latest = evolution.createGenome("minecraft:skeleton");

        assertEquals(20, evolution.getPopulationSize("minecraft:skeleton"));
        GeneticBehaviorEvolution restored = GeneticBehaviorEvolution.load(evolution.save());
        assertEquals(20, restored.getPopulationSize("minecraft:skeleton"));

        GeneticBehaviorEvolution.BehaviorGenome offspring = restored.createGenome("minecraft:skeleton");
        assertNotNull(offspring.parentA);
        assertNotNull(offspring.parentB);
        assertTrue(offspring.generation >= latest.generation);
    }

    @Test
    void generationAdvancesAfterCombatThresholdAndInvalidStoredGenomeIsRejected() {
        GeneticBehaviorEvolution evolution = new GeneticBehaviorEvolution();
        GeneticBehaviorEvolution.BehaviorGenome genome = evolution.createGenome("minecraft:spider");
        for (int i = 0; i < 50; i++) evolution.recordCombat(genome, i % 2 == 0, 2.0f, 1.0f);

        assertEquals(1, evolution.getGenerationNumber("minecraft:spider"));
        assertEquals(20, evolution.getPopulationSize("minecraft:spider"));
        assertNull(GeneticBehaviorEvolution.BehaviorGenome.fromTag(new CompoundTag()));
    }

    @Test
    void federatedSummaryIsAnonymousValidatedAndInfluencesOffspring() {
        GeneticBehaviorEvolution source = new GeneticBehaviorEvolution(new Random(5));
        GeneticBehaviorEvolution.BehaviorGenome sourceGenome = source.createGenome("zombie");
        for (int i = 0; i < 3; i++) source.recordCombat(sourceGenome, true, 0, 0);
        JsonObject profiles = source.exportFederatedProfiles();
        assertFalse(profiles.toString().contains(sourceGenome.id));
        JsonObject genes = profiles.getAsJsonObject("zombie").getAsJsonObject("genes");
        for (String key : genes.keySet()) genes.addProperty(key, 2.0);
        JsonObject profile = new JsonObject();
        profile.addProperty("contributors", 2);
        profile.add("genes", genes);
        JsonObject remoteProfiles = new JsonObject();
        remoteProfiles.add("zombie", profile);
        JsonObject response = new JsonObject();
        response.addProperty("version", 1);
        response.add("profiles", remoteProfiles);
        GeneticBehaviorEvolution local = new GeneticBehaviorEvolution(new Random(7));
        GeneticBehaviorEvolution baseline = new GeneticBehaviorEvolution(new Random(7));
        local.importFederatedProfiles(response);
        boolean different = false;
        for (int i = 0; i < 20; i++) {
            if (local.createGenome("zombie").aggression != baseline.createGenome("zombie").aggression) different = true;
        }
        assertTrue(different);
        genes.addProperty("caution", 3);
        assertThrows(IllegalArgumentException.class, () -> local.importFederatedProfiles(response));
    }

    @Test
    void rejectsInvalidProfileBeyondRetentionLimit() {
        GeneticBehaviorEvolution source = new GeneticBehaviorEvolution(new Random(5));
        GeneticBehaviorEvolution.BehaviorGenome genome = source.createGenome("zombie");
        for (int i = 0; i < 3; i++) source.recordCombat(genome, true, 0, 0);
        JsonObject genes = source.exportFederatedProfiles().getAsJsonObject("zombie").getAsJsonObject("genes");
        JsonObject profiles = new JsonObject();
        for (int i = 0; i < 129; i++) {
            JsonObject profile = new JsonObject();
            profile.addProperty("contributors", 2);
            profile.add("genes", genes.deepCopy());
            profiles.add("profile" + i, profile);
        }
        profiles.getAsJsonObject("profile128").getAsJsonObject("genes").addProperty("caution", 3);
        JsonObject response = new JsonObject();
        response.addProperty("version", 1);
        response.add("profiles", profiles);

        GeneticBehaviorEvolution local = new GeneticBehaviorEvolution(new Random(7));
        assertThrows(IllegalArgumentException.class, () -> local.importFederatedProfiles(response));
    }
}
