package me.panhaskins.itemLimiter.mixin;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shearing drops (PlayerShearEntityEvent / BlockShearEntityEvent): items spawned while a shear() runs. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void itemlimiter$shearDrop(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Limiter.shearDepth > 0 && entity instanceof ItemEntity item
                && Limiter.processItem(item.getItem(), Sources.SHEARING, Limiter.shearPlayer, true)) {
            cir.setReturnValue(false);
        }
    }
}
