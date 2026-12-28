package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Trigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.WindChargeItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Right-click with an item (Bukkit RIGHT_CLICK_AIR + PlayerLaunchProjectileEvent / crossbow shot / rod cast). */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
    @Shadow private GameType gameModeForPlayer;

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$useItem(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                     CallbackInfoReturnable<InteractionResult> cir) {
        if (gameModeForPlayer == GameType.SPECTATOR || stack.isEmpty()) return;
        boolean blocked = Limiter.handleUse(player, stack, Trigger.INTERACT);
        if (!blocked && !player.getCooldowns().isOnCooldown(stack) && isThrow(player, stack)) {
            blocked = Limiter.handleUse(player, stack, Trigger.THROW);
        }
        if (blocked) {
            player.inventoryMenu.sendAllDataToRemote();
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    private static boolean isThrow(ServerPlayer player, ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof SnowballItem || item instanceof EggItem || item instanceof EnderpearlItem
                || item instanceof ThrowablePotionItem || item instanceof ExperienceBottleItem || item instanceof WindChargeItem
                || item instanceof CrossbowItem && CrossbowItem.isCharged(stack)
                || item instanceof FishingRodItem && player.fishing == null;
    }
}
