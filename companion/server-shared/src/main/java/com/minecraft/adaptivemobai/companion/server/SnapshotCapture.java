package com.minecraft.adaptivemobai.companion.server;

import com.minecraft.adaptivemobai.companion.shared.Snapshot;
import com.minecraft.gancity.ai.ProceduralQuestService;
import com.minecraft.gancity.event.MobTierAssignmentHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class SnapshotCapture {
    private SnapshotCapture() {}

    public static Snapshot capture(ServerPlayer player) {
        ProceduralQuestService.Quest quest = ProceduralQuestService.getQuest(player.getUUID());
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(6.0));
        HitResult block = player.pick(6.0, 0.0f, false);
        double closest = start.distanceToSqr(block.getLocation());
        Mob selected = null;
        AABB search = player.getBoundingBox().expandTowards(player.getLookAngle().scale(6.0)).inflate(1.0);
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, search, m -> m.isAlive() && !m.isSpectator())) {
            var hit = mob.getBoundingBox().inflate(mob.getPickRadius()).clip(start, end);
            if (hit.isPresent()) {
                double distance = start.distanceToSqr(hit.get());
                if (distance < closest) {
                    closest = distance;
                    selected = mob;
                }
            }
        }
        boolean hasTier = selected != null && MobTierAssignmentHandler.hasAssignedTier(selected);
        String target = quest == null ? "" : quest.targetEntityId;
        if (target.length() > Snapshot.MAX_TEXT) target = target.substring(0, Snapshot.MAX_TEXT);
        return new Snapshot(target,
                quest == null ? 0 : quest.kills, quest == null ? 0 : quest.requiredKills,
                quest == null ? 0 : quest.rewardXp, hasTier ? selected.getId() : -1,
                hasTier ? MobTierAssignmentHandler.getTierFromMob(selected).getName() : "");
    }
}
