package me.panhaskins.itemLimiter.model;

/**
 * Caps for one _ENCHANT entry; -1 means "no limit".
 * {@code villager} hides trades selling a higher level, {@code enchantingTable} caps what the table offers (0 = never).
 */
public record EnchantRestriction(String name, int maxLevel, int villager, int enchantingTable) {

    /** Highest level the enchanting table may give (max_level and enchanting_table combined), -1 for no cap. */
    public int tableCap() {
        if (maxLevel < 0) return enchantingTable;
        if (enchantingTable < 0) return maxLevel;
        return Math.min(maxLevel, enchantingTable);
    }
}
