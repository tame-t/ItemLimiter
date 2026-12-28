package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Result slots: a read-only check decides whether the result may be taken (CraftItemEvent,
 * FurnaceExtractEvent, PlayerTradeEvent); the acquisition is recorded once it is taken.
 */
@Mixin(Slot.class)
public abstract class SlotMixin {
    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$mayPickup(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (!(player instanceof ServerPlayer sp)) return;
        Slot self = (Slot) (Object) this;
        ItemStack item = self.getItem();
        if (item.isEmpty()) return;
        boolean blocked;
        if (self instanceof ResultSlot) {
            blocked = Limiter.processItem(item.copy(), Sources.CRAFTING, sp, false);
        } else if (self instanceof FurnaceResultSlot) {
            blocked = Limiter.processItem(item.copy(), Sources.FURNACE, sp, false);
        } else if (self instanceof MerchantResultSlot) {
            blocked = Limiter.hasOverLimitEnchant(item, sp) || Limiter.processItem(item.copy(), Sources.TRADING, sp, false);
            if (!blocked && Limiter.active() && Limiter.wouldExceedInventory(sp, item)) {
                Limiter.sendInventoryLimit(sp);
                blocked = true;
            }
        } else {
            return;
        }
        if (blocked) cir.setReturnValue(false);
    }
}
