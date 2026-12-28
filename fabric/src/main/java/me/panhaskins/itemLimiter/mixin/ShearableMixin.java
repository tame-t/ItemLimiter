package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;
import net.minecraft.world.entity.monster.skeleton.Bogged;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Marks the duration of every vanilla shear() so its drops count as SHEARING. Dispensers shear with SoundSource.BLOCKS. */
@Mixin({Sheep.class, MushroomCow.class, SnowGolem.class, Bogged.class, CopperGolem.class, SulfurCube.class})
public abstract class ShearableMixin {
    @WrapMethod(method = "shear")
    private void itemlimiter$shear(ServerLevel level, SoundSource source, ItemStack tool, Operation<Void> original) {
        ServerPlayer previous = Limiter.shearPlayer;
        Limiter.shearPlayer = source == SoundSource.PLAYERS ? Limiter.interactingPlayer : null;
        Limiter.shearDepth++;
        try {
            original.call(level, source, tool);
        } finally {
            Limiter.shearDepth--;
            Limiter.shearPlayer = previous;
        }
    }
}
