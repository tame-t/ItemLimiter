package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Trigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** EntityShootBowEvent for bows: checked right before arrows are drawn. */
@Mixin(BowItem.class)
public abstract class BowItemMixin {
    @Inject(method = "releaseUsing", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/BowItem;draw(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Ljava/util/List;"))
    private void itemlimiter$shoot(ItemStack bow, Level level, LivingEntity entity, int remainingTime,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof ServerPlayer player && Limiter.handleUse(player, bow, Trigger.THROW)) {
            player.inventoryMenu.sendAllDataToRemote();
            cir.setReturnValue(false);
        }
    }
}
