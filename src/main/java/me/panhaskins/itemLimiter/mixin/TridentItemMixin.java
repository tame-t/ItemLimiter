package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Trigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Trident throw (not riptide): same conditions as vanilla's throw branch. */
@Mixin(TridentItem.class)
public abstract class TridentItemMixin {
    @Inject(method = "releaseUsing", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$throw(ItemStack trident, Level level, LivingEntity entity, int remainingTime,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof ServerPlayer player)) return;
        TridentItem self = (TridentItem) (Object) this;
        if (self.getUseDuration(trident, entity) - remainingTime < 10) return;
        if (EnchantmentHelper.getTridentSpinAttackStrength(trident, player) != 0.0F || trident.nextDamageWillBreak()) return;
        if (Limiter.handleUse(player, trident, Trigger.THROW)) {
            player.inventoryMenu.sendAllDataToRemote();
            cir.setReturnValue(false);
        }
    }
}
