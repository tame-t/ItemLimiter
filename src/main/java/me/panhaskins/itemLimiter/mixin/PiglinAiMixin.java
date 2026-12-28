package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** PiglinBarterEvent (no player context, global limits only). */
@Mixin(PiglinAi.class)
public abstract class PiglinAiMixin {
    @Inject(method = "getBarterResponseItems", at = @At("RETURN"), cancellable = true)
    private static void itemlimiter$barter(Piglin piglin, CallbackInfoReturnable<List<ItemStack>> cir) {
        List<ItemStack> out = new ArrayList<>(cir.getReturnValue());
        if (out.removeIf(stack -> Limiter.processItem(stack, Sources.BARTERING, null, true))) cir.setReturnValue(out);
    }
}
