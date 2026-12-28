package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** New villager / wandering trader trades: a banned trade is treated as invalid, so vanilla rolls another one. */
@Mixin(AbstractVillager.class)
public abstract class AbstractVillagerMixin {
    @ModifyExpressionValue(method = {"addOffersFromItemListings", "addOffersFromItemListingsWithoutDuplicates"},
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/trading/VillagerTrade;getOffer(Lnet/minecraft/world/level/storage/loot/LootContext;)Lnet/minecraft/world/item/trading/MerchantOffer;"))
    private static MerchantOffer itemlimiter$rollTrade(MerchantOffer offer) {
        return offer != null && Limiter.villagerBlocks(offer.getResult()) ? null : offer;
    }
}
