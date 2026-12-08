package com.minecraft.adaptivemobai.companion.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;

@Mod("adaptivemobai_companion")
public final class CompanionMod {
    public CompanionMod() {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientHooks::initialize);
    }
}
