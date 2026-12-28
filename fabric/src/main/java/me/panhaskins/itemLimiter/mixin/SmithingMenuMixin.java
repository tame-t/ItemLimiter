package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PrepareSmithingEvent and SmithItemEvent (the take check lives in ItemCombinerMenuMixin). */
@Mixin(SmithingMenu.class)
public abstract class SmithingMenuMixin {
    @Inject(method = "createResult", at = @At("TAIL"))
    private void itemlimiter$prepare(CallbackInfo ci) {
        ItemCombinerMenuAccessor self = (ItemCombinerMenuAccessor) this;
        if (!(self.itemlimiter$player() instanceof ServerPlayer player)) return;
        ItemStack result = self.itemlimiter$resultSlots().getItem(0);
        if (!result.isEmpty() && Limiter.processItem(result, Sources.SMITHING, player, false)) {
            self.itemlimiter$resultSlots().setItem(0, ItemStack.EMPTY);
        }
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void itemlimiter$onTake(Player player, ItemStack carried, CallbackInfo ci) {
        if (player instanceof ServerPlayer sp) Limiter.processItem(carried.copy(), Sources.SMITHING, sp, true);
    }
}
