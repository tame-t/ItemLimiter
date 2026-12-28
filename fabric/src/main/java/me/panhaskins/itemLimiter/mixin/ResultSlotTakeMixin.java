package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Records a crafting / furnace / trade acquisition each time a result is taken (see SlotMixin for the check). */
@Mixin({ResultSlot.class, FurnaceResultSlot.class, MerchantResultSlot.class})
public abstract class ResultSlotTakeMixin {
    @Inject(method = "onTake", at = @At("HEAD"))
    private void itemlimiter$onTake(Player player, ItemStack carried, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer sp) || carried.isEmpty()) return;
        Object self = this;
        Sources source = self instanceof ResultSlot ? Sources.CRAFTING
                : self instanceof FurnaceResultSlot ? Sources.FURNACE
                : Sources.TRADING;
        Limiter.processItem(carried.copy(), source, sp, true);
    }
}
