package me.panhaskins.itemLimiter.test;

import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.data.ItemDescriptor;
import me.panhaskins.itemLimiter.model.Sources;
import me.panhaskins.itemLimiter.model.Trigger;
import me.panhaskins.itemLimiter.util.Messager;
import me.panhaskins.itemLimiter.util.Yaml;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.nio.file.Files;
import java.nio.file.Path;

/** Exercises the default items.yml rules (MACE, ENDER_PEARL, GOLDEN_APPLE, STRENGTH_POTION, SHARPNESS_ENCHANT). */
public class ItemLimiterTests {

    private static int count(ServerPlayer p, Item item) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    private static void check(GameTestHelper h, boolean ok, String msg) {
        h.assertTrue(ok, msg);
    }

    @GameTest
    public void configLoaded(GameTestHelper h) {
        check(h, Limiter.active(), "ItemLimiter did not load");
        h.succeed();
    }

    @GameTest
    public void pickupPartialCap(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        ItemEntity e = new ItemEntity(level, p.getX(), p.getY(), p.getZ(), new ItemStack(Items.ENDER_PEARL, 16));
        e.setPickUpDelay(0);
        level.addFreshEntity(e);
        e.playerTouch(p);
        check(h, count(p, Items.ENDER_PEARL) == 8, "expected 8 pearls picked, got " + count(p, Items.ENDER_PEARL));
        check(h, e.getItem().getCount() == 8 && e.isAlive(), "expected 8 pearls left on ground, got " + e.getItem().getCount());
        e.playerTouch(p);
        check(h, count(p, Items.ENDER_PEARL) == 8, "cap exceeded on second touch");
        h.succeed();
    }

    @GameTest
    public void shiftClickFromChestCapped(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        SimpleContainer chest = new SimpleContainer(27);
        chest.setItem(0, new ItemStack(Items.ENDER_PEARL, 16));
        ChestMenu menu = ChestMenu.threeRows(1, p.getInventory(), chest);
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, p);
        check(h, count(p, Items.ENDER_PEARL) == 8, "expected 8 pearls moved, got " + count(p, Items.ENDER_PEARL));
        check(h, chest.getItem(0).getCount() == 8, "expected 8 pearls kept in chest, got " + chest.getItem(0).getCount());
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, p);
        check(h, count(p, Items.ENDER_PEARL) == 8 && chest.getItem(0).getCount() == 8, "second shift-click moved items");
        h.succeed();
    }

    @GameTest
    public void checkInventoryTrimsExtras(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.getInventory().setItem(0, new ItemStack(Items.GOLDEN_APPLE, 30));
        SimpleContainer back = new SimpleContainer(9);
        Limiter.checkInventory(p, back);
        check(h, count(p, Items.GOLDEN_APPLE) == 20, "expected 20 apples kept, got " + count(p, Items.GOLDEN_APPLE));
        check(h, back.getItem(0).getCount() == 10, "expected 10 apples returned to container");
        h.succeed();
    }

    @GameTest
    public void maceCraftingLimit(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        CraftingMenu menu = new CraftingMenu(1, p.getInventory(), ContainerLevelAccess.create(h.getLevel(), h.absolutePos(net.minecraft.core.BlockPos.ZERO)));
        menu.getSlot(2).set(new ItemStack(Items.HEAVY_CORE));
        menu.getSlot(5).set(new ItemStack(Items.BREEZE_ROD));
        check(h, menu.getSlot(0).getItem().is(Items.MACE), "mace should be craftable before the limit");
        check(h, menu.getSlot(0).mayPickup(p), "mace result should be takeable");

        // Take the result: records 1 of per_player 1 / global 1.
        ItemStack taken = menu.getSlot(0).getItem().copy();
        menu.getSlot(0).onTake(p, taken);
        menu.getSlot(2).set(new ItemStack(Items.HEAVY_CORE));
        menu.getSlot(5).set(new ItemStack(Items.BREEZE_ROD));
        check(h, menu.getSlot(0).getItem().isEmpty(), "mace result should be hidden after the limit");
        check(h, Limiter.processItem(new ItemStack(Items.MACE), Sources.CRAFTING, p, false), "crafting should be blocked");
        check(h, !Limiter.processItem(new ItemStack(Items.MACE), Sources.SMITHING, p, false), "non-blacklisted source must stay allowed");
        h.succeed();
    }

    @GameTest
    public void goldenAppleCooldown(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        ItemStack apple = new ItemStack(Items.GOLDEN_APPLE);
        check(h, !Limiter.handleUse(p, apple, Trigger.CONSUME), "first use must pass");
        check(h, !Limiter.handleUse(p, apple, Trigger.CONSUME), "same-tick repeat must pass");
        check(h, !Limiter.handleUse(p, apple, Trigger.THROW), "trigger not configured must pass");
        h.runAfterDelay(3, () -> {
            check(h, Limiter.handleUse(p, apple, Trigger.CONSUME), "use during cooldown must be blocked");
            check(h, p.getCooldowns().isOnCooldown(apple), "vanilla cooldown bar should be set");
            h.succeed();
        });
    }

    @GameTest
    public void strengthEffectCapped(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 20 * 600, 2));
        MobEffectInstance applied = p.getEffect(MobEffects.STRENGTH);
        check(h, applied != null, "strength should still be applied");
        check(h, applied.getAmplifier() == 0, "amplifier should be capped to 0, got " + applied.getAmplifier());
        check(h, applied.getDuration() <= 180 * 20, "duration should be capped to 180s, got " + applied.getDuration());
        p.removeAllEffects();
        p.addEffect(new MobEffectInstance(MobEffects.SPEED, 200, 3));
        check(h, p.getEffect(MobEffects.SPEED).getAmplifier() == 3, "unrestricted effects must not change");
        h.succeed();
    }

    @GameTest
    public void strengthPotionSources(GameTestHelper h) {
        ItemStack strong = PotionContents.createItemStack(Items.POTION, Potions.STRONG_STRENGTH);
        check(h, Limiter.processItem(strong, Sources.TREASURE, null, false), "Strength II exceeds max_level 1");
        ItemStack normal = PotionContents.createItemStack(Items.POTION, Potions.STRENGTH);
        check(h, !Limiter.processItem(normal.copy(), Sources.TREASURE, null, true), "Strength I from treasure is allowed");
        for (int i = 0; i < 5; i++) {
            check(h, !Limiter.processItem(normal.copy(), Sources.BREWING, null, true, h.getLevel(), h.absolutePos(net.minecraft.core.BlockPos.ZERO)),
                    "brew " + (i + 1) + " of global 5 should pass");
        }
        check(h, Limiter.processItem(normal.copy(), Sources.BREWING, null, true, h.getLevel(), h.absolutePos(net.minecraft.core.BlockPos.ZERO)),
                "6th brew must hit the global limit");
        h.succeed();
    }

    @GameTest
    public void sharpnessCapped(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        Holder<Enchantment> sharpness = h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS);
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(sharpness, 5);
        check(h, Limiter.hasOverLimitEnchant(sword, p), "sharpness V is over the limit");
        Limiter.capEnchantments(sword, p);
        check(h, sword.getEnchantments().getLevel(sharpness) == 1, "sword sharpness should be capped to 1");
        ItemStack book = Limiter.enchantedBook(sharpness, 3);
        Limiter.capEnchantments(book, p);
        check(h, book.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).getLevel(sharpness) == 1,
                "book sharpness should be capped to 1");
        h.succeed();
    }

    @GameTest
    public void messagesFormat(GameTestHelper h) {
        Component c = Messager.translate("&cHello <bold>World</bold>");
        check(h, c.getString().equals("Hello World"), "plain text was '" + c.getString() + "'");
        boolean red = c.getStyle().getColor() != null && c.getStyle().getColor().equals(TextColor.fromLegacyFormat(ChatFormatting.RED))
                || c.getSiblings().stream().anyMatch(s -> TextColor.fromLegacyFormat(ChatFormatting.RED).equals(s.getStyle().getColor()));
        check(h, red, "legacy &c colour lost: " + c);
        Component hover = Messager.translate("<gray><hover:show_text:'X: 1'>Steve</hover> got it");
        boolean hasHover = hover.getStyle().getHoverEvent() instanceof HoverEvent.ShowText
                || hover.getSiblings().stream().anyMatch(s -> s.getStyle().getHoverEvent() instanceof HoverEvent.ShowText);
        check(h, hasHover && hover.getString().equals("Steve got it"), "hover not converted: " + hover);
        h.succeed();
    }

    @GameTest
    public void descriptorMatching(GameTestHelper h) throws Exception {
        Path dir = Files.createTempDirectory("itemlimiter-test");
        Files.writeString(dir.resolve("d.yml"), """
                apple:
                  material: GOLDEN_APPLE
                  display_name: "&6&lSpecial Apple"
                  lore:
                    - "&7Crafted by an admin"
                anylore:
                  lore:
                    - "&7Server reward"
                nothing:
                  unbreakable: false
                """);
        Yaml yml = Yaml.load(dir, "d.yml");
        var reg = h.getLevel().registryAccess();
        ItemDescriptor apple = ItemDescriptor.parse(yml.getSection("apple"), reg);
        ItemDescriptor anyLore = ItemDescriptor.parse(yml.getSection("anylore"), reg);
        check(h, ItemDescriptor.parse(yml.getSection("nothing"), reg) == null, "descriptor with no identifying field must be rejected");

        ItemStack special = new ItemStack(Items.GOLDEN_APPLE);
        special.set(DataComponents.CUSTOM_NAME, Messager.translate("&6&lSpecial Apple"));
        special.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(java.util.List.of(
                Component.literal("extra"), Messager.translate("&7Crafted by an admin"))));
        check(h, apple.matches(special), "special apple should match");
        check(h, !apple.matches(new ItemStack(Items.GOLDEN_APPLE)), "plain apple must not match");
        ItemStack reward = new ItemStack(Items.DIAMOND);
        reward.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(java.util.List.of(Component.literal("Server reward"))));
        check(h, anyLore.matches(reward), "material-less lore descriptor should match any item");
        h.succeed();
    }
}
