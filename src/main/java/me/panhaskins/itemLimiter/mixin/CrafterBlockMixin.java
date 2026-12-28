package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** CrafterCraftEvent: an empty result makes the crafter fail like an invalid recipe. */
@Mixin(CrafterBlock.class)
public abstract class CrafterBlockMixin {
    @ModifyExpressionValue(method = "dispenseFrom", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack itemlimiter$craft(ItemStack result, @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) BlockPos pos) {
        if (!result.isEmpty() && Limiter.processItem(result.copy(), Sources.CRAFTING, null, true, level, pos)) {
            return ItemStack.EMPTY;
        }
        return result;
    }
}
