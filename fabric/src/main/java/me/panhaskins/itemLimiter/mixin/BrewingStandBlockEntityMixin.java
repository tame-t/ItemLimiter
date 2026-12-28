package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * BrewEvent: blocked bottles keep their original contents. When every brewed bottle is blocked,
 * nothing is consumed and the ingredient is ejected so the stand stops retrying.
 */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBlockEntityMixin {
    @WrapMethod(method = "doBrew")
    private static void itemlimiter$brew(Level level, BlockPos pos, NonNullList<ItemStack> items, Operation<Void> original) {
        if (!(level instanceof ServerLevel serverLevel) || !Limiter.active()) {
            original.call(level, pos, items);
            return;
        }
        ItemStack[] before = new ItemStack[4];
        for (int i = 0; i < 4; i++) before[i] = items.get(i).copy();
        original.call(level, pos, items);

        int brewed = 0;
        int blocked = 0;
        for (int i = 0; i < 3; i++) {
            ItemStack result = items.get(i);
            if (before[i].isEmpty() || result.isEmpty() || ItemStack.matches(before[i], result)) continue;
            brewed++;
            if (Limiter.processItem(result, Sources.BREWING, null, true, serverLevel, pos)) {
                items.set(i, before[i]);
                blocked++;
            }
        }
        if (brewed > 0 && blocked == brewed) {
            items.set(3, ItemStack.EMPTY);
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, before[3]);
        }
    }
}
