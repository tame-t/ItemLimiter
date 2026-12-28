package me.panhaskins.itemLimiter.data;

import me.panhaskins.itemLimiter.ItemLimiter;
import me.panhaskins.itemLimiter.model.EnchantRestriction;
import me.panhaskins.itemLimiter.model.ItemRule;
import me.panhaskins.itemLimiter.model.PotionRestriction;
import me.panhaskins.itemLimiter.model.Sources;
import me.panhaskins.itemLimiter.model.Trigger;
import me.panhaskins.itemLimiter.util.Yaml;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Parsed items.yml: rules by key, plus enchant and potion caps. */
public class ConfigItems {
    private final Map<String, ItemRule> itemCache = new HashMap<>();
    private final Map<Item, ItemRule> byItem = new IdentityHashMap<>();
    private final Map<String, EnchantRestriction> enchantCache = new HashMap<>();
    private final Map<String, PotionRestriction> potionCache = new HashMap<>();
    private final Map<MobEffect, PotionRestriction> potionByEffect = new IdentityHashMap<>();

    public ConfigItems(Yaml file, RegistryAccess registries) {
        for (String key : file.getKeys()) {
            Yaml section = file.getSection(key);
            if (section == null) continue;

            String upper = key.toUpperCase(Locale.ROOT);
            if (upper.endsWith("_ENCHANT") && (section.contains("max_level")
                    || section.contains("villager") || section.contains("enchanting_table"))) {
                enchantCache.put(upper, new EnchantRestriction(upper, section.getInt("max_level", -1),
                        section.getInt("villager", -1), section.getInt("enchanting_table", -1)));
            }
            if (upper.endsWith("_POTION") && (section.contains("max_level") || section.contains("max_duration"))) {
                potionCache.put(upper, new PotionRestriction(upper,
                        section.getInt("max_level", 0), section.getInt("max_duration", 0)));
            }

            ItemRule rule = parseItem(key, upper, section, registries);
            if (rule != null) itemCache.put(upper, rule);
        }
        buildPotionByEffect();
    }

    private void buildPotionByEffect() {
        for (Potion potion : BuiltInRegistries.POTION) {
            Identifier potionId = BuiltInRegistries.POTION.getKey(potion);
            for (MobEffectInstance effect : potion.getEffects()) {
                PotionRestriction res = potionCache.get(effectName(effect.getEffect()) + "_POTION");
                if (res == null && potionId != null) res = potionCache.get(potionId.getPath().toUpperCase(Locale.ROOT) + "_POTION");
                if (res != null) potionByEffect.putIfAbsent(effect.getEffect().value(), res);
            }
        }
        for (Map.Entry<String, PotionRestriction> entry : potionCache.entrySet()) {
            String key = entry.getKey();
            String effectName = key.substring(0, key.length() - "_POTION".length()).toLowerCase(Locale.ROOT);
            Identifier id = Identifier.tryParse(effectName);
            if (id != null) {
                BuiltInRegistries.MOB_EFFECT.getOptional(id).ifPresent(e -> potionByEffect.putIfAbsent(e, entry.getValue()));
            }
        }
    }

    /** Bukkit-style key part: the registry path in upper case, namespace dropped. */
    public static String effectName(Holder<MobEffect> effect) {
        return effect.unwrapKey().map(k -> k.identifier().getPath().toUpperCase(Locale.ROOT)).orElse("");
    }

    public static String enchantKey(Holder<Enchantment> enchant) {
        return enchant.unwrapKey().map(k -> k.identifier().getPath().toUpperCase(Locale.ROOT)).orElse("") + "_ENCHANT";
    }

    public Optional<ItemRule> getItem(String key) {
        return Optional.ofNullable(itemCache.get(key.toUpperCase(Locale.ROOT)));
    }

    public Optional<ItemRule> getItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Optional.empty();

        if (stack.is(Items.ENCHANTED_BOOK)) {
            ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            for (Holder<Enchantment> enchant : stored.keySet()) {
                Optional<ItemRule> rule = getItem(enchantKey(enchant));
                if (rule.isPresent()) return rule;
            }
        }

        if (isPotionItem(stack)) {
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents != null && contents.potion().isPresent()) {
                Holder<Potion> base = contents.potion().get();
                List<MobEffectInstance> effects = base.value().getEffects();
                if (!effects.isEmpty()) {
                    Optional<ItemRule> rule = getItem(effectName(effects.getFirst().getEffect()) + "_POTION");
                    if (rule.isPresent()) return rule;
                }
                String typeName = base.unwrapKey().map(k -> k.identifier().getPath().toUpperCase(Locale.ROOT)).orElse("");
                Optional<ItemRule> rule = getItem(typeName + "_POTION");
                if (rule.isPresent()) return rule;
                String baseName = typeName.replaceFirst("^(LONG|STRONG)_", "");
                if (!baseName.equals(typeName)) {
                    rule = getItem(baseName + "_POTION");
                    if (rule.isPresent()) return rule;
                }
            }
        }

        return Optional.ofNullable(byItem.get(stack.getItem()));
    }

    /** Items Bukkit gives a PotionMeta (base potion + custom effects). */
    public static boolean isPotionItem(ItemStack stack) {
        return stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION)
                || stack.is(Items.LINGERING_POTION) || stack.is(Items.TIPPED_ARROW);
    }

    public Optional<EnchantRestriction> getEnchantRestriction(String enchantKey) {
        return Optional.ofNullable(enchantCache.get(enchantKey.toUpperCase(Locale.ROOT)));
    }

    public Optional<PotionRestriction> getPotionRestriction(Holder<MobEffect> effect) {
        return Optional.ofNullable(potionByEffect.get(effect.value()));
    }

    private ItemRule parseItem(String name, String upper, Yaml section, RegistryAccess registries) {
        Yaml limitSection = section.getSection("limit");
        // ponytail: docs say an omitted in_inventory means "no limit"; the Paper build defaulted it to 0 (banned)
        int inInv = -1;
        int perPlayer = -1;
        int global = -1;
        if (limitSection != null) {
            inInv = limitSection.getInt("in_inventory", inInv);
            Yaml sources = limitSection.getSection("sources");
            if (sources != null) {
                perPlayer = sources.getInt("per_player", perPlayer);
                global = sources.getInt("global", global);
            }
        }
        ItemRule.Limits limits = new ItemRule.Limits(inInv, perPlayer, global);

        Yaml cooldownSection = section.getSection("cooldown");
        int cooldownTime = 0;
        EnumSet<Trigger> triggers = EnumSet.noneOf(Trigger.class);
        if (cooldownSection != null) {
            cooldownTime = cooldownSection.getInt("time", 0);
            for (String triggerName : cooldownSection.getStringList("trigger")) {
                try {
                    triggers.add(Trigger.valueOf(triggerName.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    ItemLimiter.LOGGER.warn("Unknown cooldown trigger '{}' for {}", triggerName, name);
                }
            }
        }
        ItemRule.Cooldown cooldown = new ItemRule.Cooldown(cooldownTime, triggers);

        EnumSet<Sources> blacklist = EnumSet.noneOf(Sources.class);
        for (String sourceName : section.getStringList("blacklist_sources")) {
            try {
                blacklist.add(Sources.valueOf(sourceName.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                ItemLimiter.LOGGER.warn("Unknown source '{}' for {}", sourceName, name);
            }
        }

        ItemRule.Worlds worlds = ItemRule.Worlds.NONE;
        Yaml worldsSection = section.getSection("worlds");
        if (worldsSection != null) {
            Set<String> worldList = new HashSet<>();
            for (String worldName : worldsSection.getStringList("list")) worldList.add(worldName.toLowerCase(Locale.ROOT));
            worlds = new ItemRule.Worlds(worldsSection.getBoolean("blacklist", true), Set.copyOf(worldList));
        }

        ItemRule.Exception exception = parseException(section, registries);
        Set<String> allowedEnchants = null;
        if (section.contains("allowed_enchantments")) {
            allowedEnchants = new HashSet<>();
            var enchantReg = registries.lookupOrThrow(Registries.ENCHANTMENT);
            for (String raw : section.getStringList("allowed_enchantments")) {
                String id = raw.trim().toLowerCase(Locale.ROOT);
                Identifier parsed = Identifier.tryParse(id);
                if (parsed == null || enchantReg.getOptional(parsed).isEmpty()) {
                    ItemLimiter.LOGGER.warn("Unknown enchantment '{}' in allowed_enchantments of {}", raw, name);
                }
                allowedEnchants.add(id.substring(id.indexOf(':') + 1).toUpperCase(Locale.ROOT) + "_ENCHANT");
            }
        }
        ItemRule rule = new ItemRule(upper, limits, cooldown, blacklist, worlds, exception, allowedEnchants);

        Item item = ItemDescriptor.resolveItem(name);
        if (item != null) {
            byItem.put(item, rule);
            return rule;
        }
        if (upper.endsWith("_ENCHANT")) {
            String enchant = upper.substring(0, upper.length() - "_ENCHANT".length()).toLowerCase(Locale.ROOT);
            Identifier id = Identifier.tryParse(enchant);
            if (id == null || registries.lookupOrThrow(Registries.ENCHANTMENT).getOptional(id).isEmpty()) {
                ItemLimiter.LOGGER.warn("Unknown enchantment: {} for item {}", enchant, name);
            }
        } else if (upper.endsWith("_POTION")) {
            String prefix = upper.substring(0, upper.length() - "_POTION".length()).toLowerCase(Locale.ROOT);
            Identifier id = Identifier.tryParse(prefix);
            boolean known = id != null && (BuiltInRegistries.POTION.containsKey(id) || BuiltInRegistries.MOB_EFFECT.containsKey(id));
            if (!known) ItemLimiter.LOGGER.warn("Unknown potion type: {} for item {}", prefix, name);
        } else {
            ItemLimiter.LOGGER.warn("Unknown material name in config: {}", name);
            return null;
        }
        return rule;
    }

    private static ItemRule.Exception parseException(Yaml section, RegistryAccess registries) {
        Yaml exceptionSection = section.getSection("exception");
        if (exceptionSection == null) return ItemRule.Exception.NONE;

        List<String> permissions = Stream.of("permission", "permissions")
                .flatMap(key -> readStringOrList(exceptionSection, key).stream())
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
        List<ItemDescriptor> items = new ArrayList<>();
        Yaml itemsSection = exceptionSection.getSection("items");
        if (itemsSection != null) {
            for (String itemKey : itemsSection.getKeys()) {
                Yaml itemSection = itemsSection.getSection(itemKey);
                if (itemSection == null) continue;
                ItemDescriptor descriptor = ItemDescriptor.parse(itemSection, registries);
                if (descriptor != null) items.add(descriptor);
            }
        }
        if (permissions.isEmpty() && items.isEmpty()) return ItemRule.Exception.NONE;
        return new ItemRule.Exception(permissions, items);
    }

    private static List<String> readStringOrList(Yaml s, String key) {
        return switch (s.get(key)) {
            case String value -> List.of(value);
            case List<?> values -> values.stream().filter(String.class::isInstance).map(String.class::cast).toList();
            case null, default -> List.of();
        };
    }
}
