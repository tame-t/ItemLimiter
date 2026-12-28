package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.server.commands.EffectCommands;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Collection;

/** /effect give is not capped (Bukkit cause COMMAND). */
@Mixin(EffectCommands.class)
public abstract class EffectCommandsMixin {
    @WrapMethod(method = "giveEffect")
    private static int itemlimiter$uncapped(CommandSourceStack source, Collection<? extends Entity> entities, Holder<MobEffect> effect,
                                            Integer seconds, int amplifier, boolean particles, Operation<Integer> original) {
        Limiter.uncappedEffectDepth++;
        try {
            return original.call(source, entities, effect, seconds, amplifier, particles);
        } finally {
            Limiter.uncappedEffectDepth--;
        }
    }
}
