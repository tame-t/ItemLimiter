package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TradeSelectEvent: clear the trade result when the trade is blocked. */
@Mixin(MerchantContainer.class)
public abstract class MerchantContainerMixin {
    @Shadow @Final private Merchant merchant;

    @Inject(method = "updateSellItem", at = @At("TAIL"))
    private void itemlimiter$selectTrade(CallbackInfo ci) {
        if (!(merchant.getTradingPlayer() instanceof ServerPlayer player) || !Limiter.active()) return;
        MerchantContainer self = (MerchantContainer) (Object) this;
        ItemStack result = self.getItem(2);
        if (result.isEmpty()) return;
        if (Limiter.hasOverLimitEnchant(result, player)
                || Limiter.processItem(result.copy(), Sources.TRADING, player, false)
                || Limiter.wouldExceedInventory(player, result)) {
            self.setItem(2, ItemStack.EMPTY);
            Limiter.resync(player);
        }
    }
}
