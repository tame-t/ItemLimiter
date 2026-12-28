package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import me.panhaskins.itemLimiter.model.Trigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** PlayerFishEvent CAUGHT_FISH / CAUGHT_ENTITY: FISHING cooldown trigger and FISHING source (cancels the catch). */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {
    @Shadow private Entity hookedIn;
    @Shadow private int nibble;
    @Shadow public abstract Player getPlayerOwner();
    @Shadow protected abstract boolean shouldStopFishing(Player owner);

    @Unique private boolean itemlimiter$blockedCatch;

    @Inject(method = "retrieve", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$trigger(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
        itemlimiter$blockedCatch = false;
        if (!(getPlayerOwner() instanceof ServerPlayer owner) || shouldStopFishing(owner)) return;
        if ((hookedIn != null || nibble > 0) && Limiter.handleUse(owner, rod, Trigger.FISHING)) cir.setReturnValue(0);
    }

    @ModifyExpressionValue(method = "retrieve", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<ItemStack> itemlimiter$catch(ObjectArrayList<ItemStack> items) {
        if (getPlayerOwner() instanceof ServerPlayer owner) {
            for (ItemStack stack : items) {
                if (Limiter.processItem(stack, Sources.FISHING, owner, true)) {
                    itemlimiter$blockedCatch = true;
                    Limiter.sendBlocked(owner);
                    break;
                }
            }
        }
        return items;
    }

    @Inject(method = "retrieve", cancellable = true, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/advancements/triggers/FishingRodHookedTrigger;trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/projectile/FishingHook;Ljava/util/Collection;)V"))
    private void itemlimiter$cancelCatch(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
        if (itemlimiter$blockedCatch) {
            itemlimiter$blockedCatch = false;
            cir.setReturnValue(0);
        }
    }
}
