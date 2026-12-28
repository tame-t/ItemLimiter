package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** LootGenerateEvent for containers (chests, barrels, chest minecarts, ...), credited to the opening player. */
@Mixin(LootTable.class)
public abstract class LootTableMixin {
    @ModifyExpressionValue(method = "fill", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<ItemStack> itemlimiter$treasure(ObjectArrayList<ItemStack> loot, @Local(argsOnly = true) LootParams params) {
        ServerPlayer player = params.contextMap().getOptional(LootContextParams.THIS_ENTITY) instanceof ServerPlayer p ? p : null;
        loot.removeIf(stack -> Limiter.processItem(stack, Sources.TREASURE, player, true));
        return loot;
    }
}
