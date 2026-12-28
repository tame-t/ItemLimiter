package me.panhaskins.itemLimiter;

import me.panhaskins.itemLimiter.data.ConfigItems;
import me.panhaskins.itemLimiter.util.Yaml;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

import net.minecraft.world.entity.npc.ClientSideMerchant;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnchantingTableBlock;

import java.nio.file.Files;
import java.nio.file.Path;

public class AllowedEnchantmentsTest {
    @GameTest
    public void maceKeepsOnlyAllowedEnchants(GameTestHelper h) throws Exception {
        Path dir = Files.createTempDirectory("itemlimiter-allowed");
        Files.writeString(dir.resolve("items.yml"), """
                MACE:
                  allowed_enchantments: [wind_burst, mending, unbreaking]
                """);
        ConfigItems saved = Limiter.items;
        Limiter.items = new ConfigItems(Yaml.load(dir, "items.yml"), h.getLevel().registryAccess());
        try {
            ServerPlayer p = h.makeMockServerPlayerInLevel();
            var reg = h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            ItemStack mace = new ItemStack(Items.MACE);
            for (ResourceKey<Enchantment> k : new ResourceKey[]{Enchantments.DENSITY, Enchantments.FIRE_ASPECT,
                    Enchantments.WIND_BURST, Enchantments.MENDING, Enchantments.UNBREAKING}) {
                mace.enchant(reg.getOrThrow(k), 2);
            }
            h.assertTrue(Limiter.hasOverLimitEnchant(mace, p), "density should be reported as not allowed");
            Limiter.capEnchantments(mace, p);
            var e = mace.getEnchantments();
            h.assertTrue(e.getLevel(reg.getOrThrow(Enchantments.DENSITY)) == 0, "density not removed");
            h.assertTrue(e.getLevel(reg.getOrThrow(Enchantments.FIRE_ASPECT)) == 0, "fire aspect not removed");
            h.assertTrue(e.getLevel(reg.getOrThrow(Enchantments.WIND_BURST)) == 2, "wind burst removed");
            h.assertTrue(e.getLevel(reg.getOrThrow(Enchantments.MENDING)) == 2 && e.getLevel(reg.getOrThrow(Enchantments.UNBREAKING)) == 2,
                    "mending/unbreaking removed");

            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            Holder<Enchantment> fire = reg.getOrThrow(Enchantments.FIRE_ASPECT);
            sword.enchant(fire, 2);
            Limiter.capEnchantments(sword, p);
            h.assertTrue(sword.getEnchantments().getLevel(fire) == 2, "other items must keep their enchants");
            h.succeed();
        } finally {
            Limiter.items = saved;
        }
    }

    @GameTest
    public void bannedEnchantBookCannotBeBought(GameTestHelper h) throws Exception {
        Path dir = Files.createTempDirectory("itemlimiter-trade");
        Files.writeString(dir.resolve("items.yml"), """
                DENSITY_ENCHANT:
                  max_level: 0
                """);
        ConfigItems saved = Limiter.items;
        Limiter.items = new ConfigItems(Yaml.load(dir, "items.yml"), h.getLevel().registryAccess());
        try {
            ServerPlayer p = h.makeMockServerPlayerInLevel();
            var reg = h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            ClientSideMerchant villager = new ClientSideMerchant(p);
            MerchantOffers offers = new MerchantOffers();
            offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), Limiter.enchantedBook(reg.getOrThrow(Enchantments.DENSITY), 3), 12, 1, 0.05F));
            offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), Limiter.enchantedBook(reg.getOrThrow(Enchantments.SMITE), 3), 12, 1, 0.05F));
            villager.overrideOffers(offers);
            MerchantContainer trade = new MerchantContainer(villager);

            trade.setSelectionHint(0);
            trade.setItem(0, new ItemStack(Items.EMERALD, 5));
            h.assertTrue(trade.getItem(2).isEmpty(), "density book trade must be blocked");

            trade.setItem(0, ItemStack.EMPTY);
            trade.setSelectionHint(1);
            trade.setItem(0, new ItemStack(Items.EMERALD, 5));
            h.assertTrue(trade.getItem(2).is(Items.ENCHANTED_BOOK), "smite book trade must still work");
            h.succeed();
        } finally {
            Limiter.items = saved;
        }
    }

    private static ConfigItems config(GameTestHelper h, String yml) throws Exception {
        Path dir = Files.createTempDirectory("itemlimiter-cfg");
        Files.writeString(dir.resolve("items.yml"), yml);
        return new ConfigItems(Yaml.load(dir, "items.yml"), h.getLevel().registryAccess());
    }

    @GameTest
    public void villagerFlagHidesTrades(GameTestHelper h) throws Exception {
        ConfigItems saved = Limiter.items;
        Limiter.items = config(h, """
                BREACH_ENCHANT:
                  villager: 0
                SHARPNESS_ENCHANT:
                  villager: 2
                """);
        try {
            var reg = h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            h.assertTrue(Limiter.villagerBlocks(Limiter.enchantedBook(reg.getOrThrow(Enchantments.BREACH), 1)), "breach book trade must be hidden");
            h.assertTrue(Limiter.villagerBlocks(Limiter.enchantedBook(reg.getOrThrow(Enchantments.SHARPNESS), 3)), "sharpness III above villager: 2");
            h.assertFalse(Limiter.villagerBlocks(Limiter.enchantedBook(reg.getOrThrow(Enchantments.SHARPNESS), 2)), "sharpness II allowed");
            h.assertFalse(Limiter.villagerBlocks(Limiter.enchantedBook(reg.getOrThrow(Enchantments.SMITE), 5)), "smite unrestricted");
            h.assertTrue(Limiter.items.getEnchantRestriction("BREACH_ENCHANT").get().maxLevel() == -1,
                    "villager-only entry must not cap the enchant elsewhere");
            h.succeed();
        } finally {
            Limiter.items = saved;
        }
    }

    /** Counts how often a book's offered clues are density over many enchanting seeds. */
    private static int densityClues(GameTestHelper h, ServerPlayer p) {
        BlockPos table = h.absolutePos(new BlockPos(3, 1, 3));
        int id = h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap()
                .getId(h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.DENSITY));
        int hits = 0;
        for (int i = 0; i < 300; i++) {
            p.onEnchantmentPerformed(new ItemStack(Items.BOOK), 0);
            EnchantmentMenu menu = new EnchantmentMenu(1, p.getInventory(), ContainerLevelAccess.create(h.getLevel(), table));
            menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 3));
            menu.getSlot(0).set(new ItemStack(Items.BOOK));
            for (int slot = 0; slot < 3; slot++) if (menu.enchantClue[slot] == id) hits++;
        }
        return hits;
    }

    @GameTest
    public void enchantingTableFlagHidesEnchant(GameTestHelper h) throws Exception {
        BlockPos table = new BlockPos(3, 1, 3);
        h.setBlock(table, Blocks.ENCHANTING_TABLE);
        for (BlockPos offset : EnchantingTableBlock.BOOKSHELF_OFFSETS) h.setBlock(table.offset(offset), Blocks.BOOKSHELF);
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        ConfigItems saved = Limiter.items;
        try {
            Limiter.items = config(h, "STONE: {}");
            int before = densityClues(h, p);
            h.assertTrue(before > 0, "density never offered even without a rule; test is not meaningful");
            Limiter.items = config(h, """
                    DENSITY_ENCHANT:
                      enchanting_table: 0
                    """);
            int after = densityClues(h, p);
            h.assertTrue(after == 0, "density still offered " + after + " times");
            h.succeed();
        } finally {
            Limiter.items = saved;
        }
    }
}
