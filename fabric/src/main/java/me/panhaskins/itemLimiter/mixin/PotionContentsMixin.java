package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import org.spongepowered.asm.mixin.Mixin;

/** Effects applied here are not capped (the Paper build ignored this cause). */
@Mixin(net.minecraft.world.item.alchemy.PotionContents.class)
public abstract class PotionContentsMixin {
    @WrapMethod(method = "onConsume")
    private void itemlimiter$uncapped(final net.minecraft.world.level.Level level, final net.minecraft.world.entity.LivingEntity user, final net.minecraft.world.item.ItemStack stack, final net.minecraft.world.item.component.Consumable consumable, Operation<Void> original) {
        if (level.isClientSide()) {
            original.call(level, user, stack, consumable);
            return;
        }
        Limiter.uncappedEffectDepth++;
        try {
            original.call(level, user, stack, consumable);
        } finally {
            Limiter.uncappedEffectDepth--;
        }
    }
}
