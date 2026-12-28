package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

/** Conduit power is not capped (Bukkit cause CONDUIT). */
@Mixin(ConduitBlockEntity.class)
public abstract class ConduitBlockEntityMixin {
    @WrapMethod(method = "applyEffects")
    private static void itemlimiter$uncapped(Level level, BlockPos pos, List<BlockPos> effectBlocks, Operation<Void> original) {
        if (level.isClientSide()) {
            original.call(level, pos, effectBlocks);
            return;
        }
        Limiter.uncappedEffectDepth++;
        try {
            original.call(level, pos, effectBlocks);
        } finally {
            Limiter.uncappedEffectDepth--;
        }
    }
}
