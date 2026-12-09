package com.minecraft.gancity.ml;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.Set;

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
    void breedingUsesDistinctParentsAndIntroducesNewLineages() {
        GeneticBehaviorEvolution evolution = new GeneticBehaviorEvolution(new Random(5));
        GeneticBehaviorEvolution.BehaviorGenome first = evolution.createGenome("minecraft:spider");
        GeneticBehaviorEvolution.BehaviorGenome second = evolution.createGenome("minecraft:spider");
        assertEquals(first.id, second.parentA);
        assertEquals(first.id, second.parentB);
        GeneticBehaviorEvolution.BehaviorGenome child = evolution.createGenome("minecraft:spider");
        assertNotEquals(child.parentA, child.parentB);

        for (int i = 0; i < 50; i++) evolution.recordCombat(first, true, 0, 0);

        ListTag species = evolution.save().getList("Species", Tag.TAG_COMPOUND);
        ListTag genomes = species.getCompound(0).getList("Genomes", Tag.TAG_COMPOUND);
        Set<String> existing = Set.of(first.id, second.id, child.id);
        int immigrants = 0;
        for (int i = 0; i < genomes.size(); i++) {
            GeneticBehaviorEvolution.BehaviorGenome genome =
                    GeneticBehaviorEvolution.BehaviorGenome.fromTag(genomes.getCompound(i));
            if (existing.contains(genome.id)) continue;
            if (genome.parentA == null && genome.parentB == null) {
                immigrants++;
            } else if (genome.parentA != null && genome.parentB != null) {
                assertNotEquals(genome.parentA, genome.parentB);
            }
        }
        assertEquals(2, immigrants);
    }

    @Test
    void configuredRatesControlBreedingAndRejectInvalidValues() {
        GeneticBehaviorEvolution evolution = new GeneticBehaviorEvolution(new Random(5));
        evolution.setEvolutionRates(0.0f, 0.0f);
        GeneticBehaviorEvolution.BehaviorGenome parent = evolution.createGenome("zombie");
        GeneticBehaviorEvolution.BehaviorGenome child = evolution.createGenome("zombie");
        assertEquals(parent.id, child.parentA);
        assertNull(child.parentB);
        assertEquals(parent.aggression, child.aggression);
        assertEquals(parent.caution, child.caution);
        assertEquals(parent.teamwork, child.teamwork);
        assertEquals(parent.actionWeights, child.actionWeights);

        evolution.setEvolutionRates(1.0f, 1.0f);
        GeneticBehaviorEvolution.BehaviorGenome mutated = evolution.createGenome("zombie");
        assertNotNull(mutated.parentB);
        assertNotEquals(child.actionWeights, mutated.actionWeights);
        assertThrows(IllegalArgumentException.class, () -> evolution.setEvolutionRates(Float.NaN, 1.0f));
        assertThrows(IllegalArgumentException.class, () -> evolution.setEvolutionRates(0.0f, 1.01f));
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
