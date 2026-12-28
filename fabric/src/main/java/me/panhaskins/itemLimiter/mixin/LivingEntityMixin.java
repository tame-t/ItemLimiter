package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Trigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    /** PlayerItemConsumeEvent: cooldown check, and remembers the item for FOOD effect exceptions. */
    @WrapOperation(method = "completeUsingItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;finishUsingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack itemlimiter$consume(ItemStack stack, Level level, LivingEntity user, Operation<ItemStack> original) {
        if (!(user instanceof ServerPlayer player)) return original.call(stack, level, user);
        if (Limiter.handleUse(player, stack, Trigger.CONSUME)) {
            Limiter.resync(player);
            return stack;
        }
        ItemStack previous = Limiter.consumingStack;
        Limiter.consumingStack = stack.copy();
        try {
            return original.call(stack, level, user);
        } finally {
            Limiter.consumingStack = previous;
        }
    }

    /** EntityPotionEffectEvent: cap or block restricted effects on players. */
    @WrapMethod(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z")
    private boolean itemlimiter$addEffect(MobEffectInstance effect, Entity source, Operation<Boolean> original) {
        if ((Object) this instanceof ServerPlayer player) {
            effect = Limiter.capEffect(player, effect);
            if (effect == null) return false;
        }
        return original.call(effect, source);
    }
}
