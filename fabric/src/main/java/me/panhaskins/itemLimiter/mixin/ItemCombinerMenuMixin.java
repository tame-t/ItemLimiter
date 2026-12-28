package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Smithing table result take check (SmithingMenu inherits this mayPickup). */
@Mixin(ItemCombinerMenu.class)
public abstract class ItemCombinerMenuMixin {
    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$mayPickup(Player player, boolean hasItem, CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof SmithingMenu) || !(player instanceof ServerPlayer sp)) return;
        ItemStack result = ((ItemCombinerMenuAccessor) this).itemlimiter$resultSlots().getItem(0);
        if (Limiter.processItem(result.copy(), Sources.SMITHING, sp, false)) cir.setReturnValue(false);
    }
}
