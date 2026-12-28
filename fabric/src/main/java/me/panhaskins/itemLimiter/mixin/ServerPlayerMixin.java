package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** InventoryCloseEvent: re-check caps next tick; extras go back into the closed storage container, else drop. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "doCloseContainer", at = @At("HEAD"))
    private void itemlimiter$close(CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (!Limiter.active()) return;
        Container storage = storageOf(self.containerMenu, self.getInventory());
        Limiter.runNextTick(() -> Limiter.checkInventory(self, storage));
    }

    /** Villagers that already have a banned trade lose it when someone opens their trade screen. */
    @Inject(method = "sendMerchantOffers", at = @At("HEAD"))
    private void itemlimiter$offers(int containerId, net.minecraft.world.item.trading.MerchantOffers offers, int level, int xp,
                                    boolean showProgress, boolean canRestock, CallbackInfo ci) {
        offers.removeIf(offer -> Limiter.villagerBlocks(offer.getResult()));
    }

    private static Container storageOf(AbstractContainerMenu menu, Inventory inventory) {
        for (Slot slot : menu.slots) {
            Container c = slot.container;
            if (c == inventory) continue;
            if (c instanceof BaseContainerBlockEntity || c instanceof CompoundContainer
                    || c instanceof ContainerEntity || c instanceof PlayerEnderChestContainer) return c;
        }
        return null;
    }
}
