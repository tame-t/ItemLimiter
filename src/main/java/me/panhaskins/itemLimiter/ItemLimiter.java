package me.panhaskins.itemLimiter;

import me.panhaskins.itemLimiter.data.ConfigItems;
import me.panhaskins.itemLimiter.data.UsageTracker;
import me.panhaskins.itemLimiter.model.Trigger;
import me.panhaskins.itemLimiter.util.Yaml;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public final class ItemLimiter implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("ItemLimiter");

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(ItemLimiter::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (Limiter.usage != null) Limiter.usage.close();
            Limiter.unload();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> Limiter.tick());

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            Limiter.runNextTick(() -> Limiter.checkInventory(player, null));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Limiter.forgetPlayer(handler.getPlayer().getUUID()));

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                player instanceof ServerPlayer sp && Limiter.handleUse(sp, sp.getMainHandItem(), Trigger.DAMAGE)
                        ? InteractionResult.FAIL : InteractionResult.PASS);

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !(player instanceof ServerPlayer sp) || !Limiter.handleUse(sp, sp.getMainHandItem(), Trigger.BLOCK_BREAK));

        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                player instanceof ServerPlayer sp && Limiter.handleUse(sp, sp.getItemInHand(hand), Trigger.INTERACT)
                        ? InteractionResult.FAIL : InteractionResult.PASS);

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            ItemStack stack = sp.getItemInHand(hand);
            BlockState state = level.getBlockState(hit.getBlockPos());
            boolean blocked = Limiter.handleUse(sp, stack, Trigger.INTERACT);
            if (!blocked && stack.is(Items.SHEARS) && (state.is(Blocks.PUMPKIN)
                    || state.getBlock() instanceof BeehiveBlock && state.getValue(BeehiveBlock.HONEY_LEVEL) >= BeehiveBlock.MAX_HONEY_LEVELS)) {
                blocked = Limiter.handleUse(sp, stack, Trigger.SHEAR);
            }
            if (!blocked && hand == InteractionHand.MAIN_HAND && stack.getItem() instanceof HoeItem && isHarvestable(state)) {
                blocked = Limiter.handleUse(sp, stack, Trigger.BLOCK_BREAK);
            }
            if (!blocked) return InteractionResult.PASS;
            Limiter.resync(sp);
            return InteractionResult.FAIL;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            ItemStack stack = sp.getItemInHand(hand);
            if (stack.is(Items.SHEARS) && entity instanceof Shearable shearable && shearable.readyForShearing()
                    && Limiter.handleUse(sp, stack, Trigger.SHEAR)) {
                Limiter.resync(sp);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
    }

    /** Right-click harvests that Bukkit reports as PlayerHarvestBlockEvent. */
    private static boolean isHarvestable(BlockState state) {
        return state.getBlock() instanceof SweetBerryBushBlock && state.getValue(SweetBerryBushBlock.AGE) > 1
                || state.getBlock() instanceof CaveVines && state.getValue(CaveVines.BERRIES);
    }

    private static void start(MinecraftServer server) {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("itemlimiter");
        Yaml config = Yaml.load(dir, "config.yml");
        Yaml messages = Yaml.load(dir, "messages.yml");
        Yaml.load(dir, "examples.yml");
        ConfigItems items = new ConfigItems(Yaml.load(dir, "items.yml"), server.registryAccess());
        UsageTracker usage = new UsageTracker(server.getWorldPath(LevelResource.ROOT).resolve("itemlimiter_usage.json"));
        Limiter.load(server, items, usage, config, messages);
        LOGGER.info("ItemLimiter enabled (config: {})", dir);
    }
}
