package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import org.spongepowered.asm.mixin.Mixin;

/** Effects applied here are not capped (the Paper build ignored this cause). */
@Mixin(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion.class)
public abstract class ThrownSplashPotionMixin {
    @WrapMethod(method = "onHitAsPotion")
    private void itemlimiter$uncapped(final net.minecraft.server.level.ServerLevel level, final net.minecraft.world.item.ItemStack potionItem, final net.minecraft.world.phys.HitResult hitResult, Operation<Void> original) {
        Limiter.uncappedEffectDepth++;
        try {
            original.call(level, potionItem, hitResult);
        } finally {
            Limiter.uncappedEffectDepth--;
        }
    }
}
