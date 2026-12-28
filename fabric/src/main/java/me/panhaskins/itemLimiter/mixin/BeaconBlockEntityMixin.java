package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import org.spongepowered.asm.mixin.Mixin;

/** Beacon effects are not capped (Bukkit cause BEACON). */
@Mixin(BeaconBlockEntity.class)
public abstract class BeaconBlockEntityMixin {
    @WrapMethod(method = "applyEffects")
    private static void itemlimiter$uncapped(Level level, BlockPos pos, int levels, Holder<MobEffect> primary,
                                             Holder<MobEffect> secondary, Operation<Void> original) {
        if (level.isClientSide()) {
            original.call(level, pos, levels, primary, secondary);
            return;
        }
        Limiter.uncappedEffectDepth++;
        try {
            original.call(level, pos, levels, primary, secondary);
        } finally {
            Limiter.uncappedEffectDepth--;
        }
    }
}
