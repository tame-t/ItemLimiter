package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * InventoryClickEvent / InventoryDragEvent: in_inventory caps for items moved into the player's inventory.
 * Cancelled clicks are corrected on the client by vanilla's container sync.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin {
    @Shadow private int quickcraftStatus;
    @Shadow @Final private Set<Slot> quickcraftSlots;
    @Shadow public abstract ItemStack getCarried();
    @Shadow protected abstract void resetQuickCraft();

    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$click(int slotIndex, int button, ContainerInput input, Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer sp) || !Limiter.active()) return;
        AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
        boolean validSlot = slotIndex >= 0 && slotIndex < self.slots.size();

        if (input == ContainerInput.QUICK_MOVE && validSlot) {
            // Shift-click out of a container into the inventory.
            Slot slot = self.slots.get(slotIndex);
            if (slot.container == sp.getInventory() || !slot.hasItem()) return;
            // Partial moves only out of plain storage slots; result slots would hand out unpaid items.
            boolean plain = slot.getClass() == Slot.class;
            if (Limiter.handleIncomingItem(sp, slot.getItem(), plain)) {
                slot.setChanged();
                ci.cancel();
            }
        } else if (input == ContainerInput.PICKUP && validSlot && (button == 0 || button == 1)) {
            // Placing / swapping the cursor stack into an inventory slot.
            Slot slot = self.slots.get(slotIndex);
            if (slot.container != sp.getInventory() || getCarried().isEmpty()) return;
            if (Limiter.handleIncomingItem(sp, getCarried(), true)) ci.cancel();
        } else if (input == ContainerInput.QUICK_CRAFT && AbstractContainerMenu.getQuickcraftHeader(button) == 2
                && quickcraftStatus == 1 && !getCarried().isEmpty()) {
            // End of a drag that spreads the cursor stack over inventory slots.
            boolean intoInventory = quickcraftSlots.stream().anyMatch(s -> s.container == sp.getInventory());
            if (intoInventory && Limiter.handleIncomingItem(sp, getCarried(), false)) {
                resetQuickCraft();
                ci.cancel();
            }
        }
    }
}
