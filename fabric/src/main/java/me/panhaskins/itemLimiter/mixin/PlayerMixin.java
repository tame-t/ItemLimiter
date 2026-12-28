package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/** Remembers which player is interacting with an entity, so shear() knows who sheared. */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @WrapMethod(method = "interactOn")
    private InteractionResult itemlimiter$interactOn(Entity entity, InteractionHand hand, Vec3 location, Operation<InteractionResult> original) {
        if (!((Object) this instanceof ServerPlayer player)) return original.call(entity, hand, location);
        ServerPlayer previous = Limiter.interactingPlayer;
        Limiter.interactingPlayer = player;
        try {
            return original.call(entity, hand, location);
        } finally {
            Limiter.interactingPlayer = previous;
        }
    }
}
