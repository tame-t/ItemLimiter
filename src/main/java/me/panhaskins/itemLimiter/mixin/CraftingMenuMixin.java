package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** PrepareItemCraftEvent: hide the result when crafting it is blocked (3x3 table and 2x2 inventory grid). */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
    @ModifyVariable(method = "slotChangedCraftingGrid", name = "result", at = @At("STORE"))
    private static ItemStack itemlimiter$prepareCraft(ItemStack result, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) Player player) {
        if (player instanceof ServerPlayer sp && !result.isEmpty()
                && Limiter.processItem(result.copy(), Sources.CRAFTING, sp, false)) {
            return ItemStack.EMPTY;
        }
        return result;
    }
}
