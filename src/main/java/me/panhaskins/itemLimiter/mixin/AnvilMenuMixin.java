package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** PrepareAnvilEvent (caps enchants on the result, or hides it) and taking the result. */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Inject(method = "createResult", at = @At("TAIL"))
    private void itemlimiter$prepare(CallbackInfo ci) {
        ItemCombinerMenuAccessor self = (ItemCombinerMenuAccessor) this;
        if (!(self.itemlimiter$player() instanceof ServerPlayer player)) return;
        ItemStack result = self.itemlimiter$resultSlots().getItem(0);
        if (result.isEmpty() || !Limiter.active()) return;
        ItemStack before = result.copy();
        if (Limiter.processItem(result, Sources.ANVIL, player, false)) {
            self.itemlimiter$resultSlots().setItem(0, ItemStack.EMPTY);
            Limiter.resync(player);
        } else if (!ItemStack.matches(before, result)) {
            Limiter.resync(player);
        }
    }

    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$mayPickup(Player player, boolean hasItem, CallbackInfoReturnable<Boolean> cir) {
        ItemStack result = ((ItemCombinerMenuAccessor) this).itemlimiter$resultSlots().getItem(0);
        if (player instanceof ServerPlayer sp && Limiter.processItem(result.copy(), Sources.ANVIL, sp, false)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void itemlimiter$onTake(Player player, ItemStack carried, CallbackInfo ci) {
        if (player instanceof ServerPlayer sp) Limiter.processItem(carried.copy(), Sources.ANVIL, sp, true);
    }
}
