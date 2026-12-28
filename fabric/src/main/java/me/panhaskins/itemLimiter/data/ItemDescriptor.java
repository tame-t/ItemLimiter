package me.panhaskins.itemLimiter.data;

import me.panhaskins.itemLimiter.ItemLimiter;
import me.panhaskins.itemLimiter.util.Messager;
import me.panhaskins.itemLimiter.util.Yaml;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Item descriptor parsed from YAML (DeluxeMenus-style fields) and matched with subset semantics:
 * every field that is set must be satisfied, unset fields are ignored.
 */
public record ItemDescriptor(
        Predicate<ItemStack> material,
        String displayNamePlain,
        String itemNamePlain,
        List<String> lorePlain,
        Integer customModelData,
        Identifier itemModel,
        Boolean unbreakable,
        Integer durability,
        List<List<DataComponentType<?>>> hiddenFlags,
        Map<ResourceKey<Enchantment>, Integer> enchantments,
        Map<ResourceKey<Enchantment>, Integer> storedEnchants,
        Integer rgb,
        Integer potionColor,
        ResourceKey<Potion> basePotion,
        List<EffectReq> potionEffects,
        List<PatternReq> bannerPatterns,
        ResourceKey<TrimMaterial> trimMaterial,
        ResourceKey<TrimPattern> trimPattern,
        String skullOwner
) {
    public record EffectReq(ResourceKey<MobEffect> effect, int duration, int amplifier) {}
    public record PatternReq(DyeColor color, ResourceKey<BannerPattern> pattern) {}

    private static final List<String> EXTERNAL_PREFIXES = List.of("hdb-", "itemsadder-", "oraxen-", "nexo-", "mmoitems-");

    // ---------- Parsing ----------

    /** Material-optional parse (used by {@code exception.items.*}); null when invalid. */
    public static ItemDescriptor parse(Yaml section, RegistryAccess registries) {
        String where = section.getCurrentPath();
        String materialRaw = section.getString("material");
        Predicate<ItemStack> material = null;
        if (materialRaw != null && !materialRaw.isBlank()) material = parseMaterial(materialRaw.trim(), where);

        String displayRaw = section.getString("display_name", section.getString("name"));
        String itemNameRaw = section.getString("item_name");
        List<String> lore = null;
        List<String> rawLore = section.getStringList("lore");
        if (!rawLore.isEmpty()) {
            lore = new ArrayList<>(rawLore.size());
            for (String line : rawLore) lore.add(plain(line));
        }

        Integer customModel = readInt(section, "custom_model_data", "model_data");
        Identifier itemModel = null;
        String itemModelRaw = section.getString("item_model");
        if (itemModelRaw != null) {
            itemModel = Identifier.tryParse(itemModelRaw.toLowerCase(Locale.ROOT));
            if (itemModel == null) warn("Invalid item_model '" + itemModelRaw + "' at '" + where + "'");
        }
        Boolean unbreakable = section.get("unbreakable") instanceof Boolean b ? b : null;
        Integer durability = readInt(section, "durability");

        List<List<DataComponentType<?>>> flags = new ArrayList<>();
        for (String flag : section.getStringList("item_flags")) {
            List<DataComponentType<?>> hidden = flagComponents(flag.trim().toUpperCase(Locale.ROOT));
            if (hidden == null) warn("Unknown ItemFlag: " + flag);
            else flags.add(hidden);
        }

        var enchantReg = registries.lookupOrThrow(Registries.ENCHANTMENT);
        Map<ResourceKey<Enchantment>, Integer> enchants = parseEnchants(section.getStringList("enchantments"), enchantReg);
        Map<ResourceKey<Enchantment>, Integer> stored = parseEnchants(section.getStringList("stored_enchants"), enchantReg);

        Integer rgb = parseColor(section.getString("rgb"), "rgb");
        Integer potionColor = parseColor(section.getString("potion_color"), "potion_color");

        ResourceKey<Potion> basePotion = null;
        String basePotionRaw = section.getString("base_potion");
        if (basePotionRaw != null) {
            basePotion = key(registries.lookupOrThrow(Registries.POTION), Registries.POTION, basePotionRaw);
            if (basePotion == null) warn("Unknown potion type '" + basePotionRaw + "'");
        }

        List<EffectReq> effects = new ArrayList<>();
        for (String entry : section.getStringList("potion_effects")) {
            String[] parts = entry.split(";");
            ResourceKey<MobEffect> effect = key(registries.lookupOrThrow(Registries.MOB_EFFECT), Registries.MOB_EFFECT, parts[0]);
            if (effect == null) { warn("Unknown potion effect '" + parts[0] + "'"); continue; }
            effects.add(new EffectReq(effect,
                    parts.length > 1 ? parseIntOr(parts[1], 200) : 200,
                    parts.length > 2 ? parseIntOr(parts[2], 0) : 0));
        }

        List<PatternReq> patterns = new ArrayList<>();
        for (String entry : section.getStringList("banner_meta")) {
            String[] parts = entry.split(";", 2);
            if (parts.length != 2) continue;
            DyeColor color = DyeColor.byName(parts[0].trim().toLowerCase(Locale.ROOT), null);
            if (color == null) { warn("Unknown banner color '" + parts[0] + "'"); continue; }
            ResourceKey<BannerPattern> pattern = key(registries.lookupOrThrow(Registries.BANNER_PATTERN), Registries.BANNER_PATTERN, parts[1]);
            if (pattern == null) { warn("Unknown banner pattern '" + parts[1] + "'"); continue; }
            patterns.add(new PatternReq(color, pattern));
        }

        ResourceKey<TrimMaterial> trimMaterial = null;
        String trimMatRaw = section.getString("trim_material");
        if (trimMatRaw != null && !trimMatRaw.isBlank()) {
            trimMaterial = key(registries.lookupOrThrow(Registries.TRIM_MATERIAL), Registries.TRIM_MATERIAL, trimMatRaw);
            if (trimMaterial == null) warn("Unknown trim material '" + trimMatRaw + "'");
        }
        ResourceKey<TrimPattern> trimPattern = null;
        String trimPatRaw = section.getString("trim_pattern");
        if (trimPatRaw != null && !trimPatRaw.isBlank()) {
            trimPattern = key(registries.lookupOrThrow(Registries.TRIM_PATTERN), Registries.TRIM_PATTERN, trimPatRaw);
            if (trimPattern == null) warn("Unknown trim pattern '" + trimPatRaw + "'");
        }

        ItemDescriptor d = new ItemDescriptor(
                material,
                displayRaw == null ? null : plain(displayRaw),
                itemNameRaw == null ? null : plain(itemNameRaw),
                lore, customModel, itemModel, unbreakable, durability,
                flags.isEmpty() ? null : List.copyOf(flags),
                enchants, stored, rgb, potionColor, basePotion,
                effects.isEmpty() ? null : List.copyOf(effects),
                patterns.isEmpty() ? null : List.copyOf(patterns),
                trimMaterial, trimPattern,
                section.getString("skull_owner"));

        if (material == null && !d.hasIdentifyingField()) {
            warn("Item descriptor at '" + where + "' has no material and no identifying metadata; ignored.");
            return null;
        }
        return d;
    }

    private static Predicate<ItemStack> parseMaterial(String raw, String where) {
        if (raw.startsWith("basehead-")) {
            String base64 = raw.substring("basehead-".length());
            return stack -> stack.is(Items.PLAYER_HEAD) && hasTexture(stack, base64);
        }
        for (String prefix : EXTERNAL_PREFIXES) {
            if (raw.startsWith(prefix)) {
                warn("Item descriptor at '" + where + "' uses material '" + raw
                        + "' (a Bukkit plugin item), which does not exist on Fabric; this descriptor will never match.");
                return stack -> false;
            }
        }
        Item item = resolveItem(raw);
        if (item == null) {
            warn("Unknown material in item descriptor: " + raw);
            return stack -> false;
        }
        return stack -> stack.is(item);
    }

    /** Accepts {@code GOLDEN_APPLE}, {@code golden_apple} or {@code namespace:path}. */
    public static Item resolveItem(String raw) {
        Identifier id = Identifier.tryParse(raw.trim().toLowerCase(Locale.ROOT));
        if (id == null) return null;
        return BuiltInRegistries.ITEM.getOptional(id).filter(i -> i != Items.AIR).orElse(null);
    }

    private static boolean hasTexture(ItemStack stack, String base64) {
        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        if (profile == null) return false;
        return profile.partialProfile().properties().get("textures").stream()
                .anyMatch(p -> base64.equals(p.value()));
    }

    /** Bukkit ItemFlag -> the components that flag hides through the tooltip_display component. */
    private static List<DataComponentType<?>> flagComponents(String flag) {
        return switch (flag) {
            case "HIDE_ENCHANTS" -> List.of(DataComponents.ENCHANTMENTS);
            case "HIDE_ATTRIBUTES" -> List.of(DataComponents.ATTRIBUTE_MODIFIERS);
            case "HIDE_UNBREAKABLE" -> List.of(DataComponents.UNBREAKABLE);
            case "HIDE_DESTROYS" -> List.of(DataComponents.CAN_BREAK);
            case "HIDE_PLACED_ON" -> List.of(DataComponents.CAN_PLACE_ON);
            case "HIDE_DYE" -> List.of(DataComponents.DYED_COLOR);
            case "HIDE_ARMOR_TRIM" -> List.of(DataComponents.TRIM);
            case "HIDE_STORED_ENCHANTS" -> List.of(DataComponents.STORED_ENCHANTMENTS);
            // ponytail: Paper maps this flag to many tooltip components; matching any of the common ones
            case "HIDE_ADDITIONAL_TOOLTIP" -> List.of(DataComponents.POTION_CONTENTS, DataComponents.BANNER_PATTERNS,
                    DataComponents.FIREWORKS, DataComponents.FIREWORK_EXPLOSION, DataComponents.WRITTEN_BOOK_CONTENT,
                    DataComponents.BUNDLE_CONTENTS, DataComponents.CONTAINER, DataComponents.JUKEBOX_PLAYABLE,
                    DataComponents.MAP_ID);
            default -> null;
        };
    }

    private static Map<ResourceKey<Enchantment>, Integer> parseEnchants(List<String> raw, HolderLookup.RegistryLookup<Enchantment> reg) {
        if (raw.isEmpty()) return null;
        Map<ResourceKey<Enchantment>, Integer> map = new LinkedHashMap<>();
        for (String entry : raw) {
            String[] parts = entry.split(";", 2);
            if (parts[0].isBlank()) continue;
            ResourceKey<Enchantment> ench = key(reg, Registries.ENCHANTMENT, parts[0]);
            if (ench == null) { warn("Unknown enchantment '" + parts[0] + "'"); continue; }
            int level = 1;
            if (parts.length == 2) {
                try { level = Integer.parseInt(parts[1].trim()); }
                catch (NumberFormatException ex) { warn("Invalid enchantment level in '" + entry + "'"); }
            }
            map.put(ench, level);
        }
        return map.isEmpty() ? null : Map.copyOf(map);
    }

    /** Resolves {@code name} (bare names default to the minecraft namespace) to a key that exists in {@code reg}. */
    static <T> ResourceKey<T> key(HolderLookup.RegistryLookup<T> reg, ResourceKey<? extends Registry<T>> registry, String name) {
        Identifier id = Identifier.tryParse(name.trim().toLowerCase(Locale.ROOT));
        if (id == null) return null;
        ResourceKey<T> key = ResourceKey.create(registry, id);
        return reg.get(key).isPresent() ? key : null;
    }

    private static Integer parseColor(String raw, String field) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.split(",");
        if (parts.length != 3) { warn("Invalid " + field + " value '" + raw + "', expected R,G,B"); return null; }
        try {
            int r = clamp(Integer.parseInt(parts[0].trim()));
            int g = clamp(Integer.parseInt(parts[1].trim()));
            int b = clamp(Integer.parseInt(parts[2].trim()));
            return (r << 16) | (g << 8) | b;
        } catch (NumberFormatException ex) {
            warn("Invalid " + field + " value '" + raw + "'");
            return null;
        }
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    private static int parseIntOr(String raw, int fallback) {
        try { return Integer.parseInt(raw.trim()); } catch (NumberFormatException ex) { return fallback; }
    }

    private static Integer readInt(Yaml section, String... keys) {
        for (String k : keys) if (section.get(k) instanceof Number n) return n.intValue();
        return null;
    }

    private static String plain(String formatted) { return Messager.translate(formatted).getString(); }

    private static void warn(String msg) { ItemLimiter.LOGGER.warn(msg); }

    private boolean hasIdentifyingField() {
        return displayNamePlain != null || itemNamePlain != null || lorePlain != null
                || customModelData != null || itemModel != null || enchantments != null
                || storedEnchants != null || basePotion != null || potionEffects != null
                || bannerPatterns != null || (trimMaterial != null && trimPattern != null)
                || skullOwner != null || rgb != null || potionColor != null
                || Boolean.TRUE.equals(unbreakable);
    }

    // ---------- Matching ----------

    /** Value set on the stack itself (not the item's default), mirroring Bukkit ItemMeta. */
    private static <T> T patched(ItemStack stack, DataComponentType<T> type) {
        return stack.getComponentsPatch().get(DataComponentMap.EMPTY, type);
    }

    public boolean matches(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (material != null && !material.test(stack)) return false;

        if (displayNamePlain != null) {
            Component name = stack.get(DataComponents.CUSTOM_NAME);
            if (!displayNamePlain.equals(name == null ? "" : name.getString())) return false;
        }
        if (itemNamePlain != null) {
            Component name = patched(stack, DataComponents.ITEM_NAME);
            if (!itemNamePlain.equals(name == null ? "" : name.getString())) return false;
        }
        if (lorePlain != null) {
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null) return false;
            for (String expected : lorePlain) {
                if (lore.lines().stream().noneMatch(line -> expected.equals(line.getString()))) return false;
            }
        }
        if (customModelData != null) {
            CustomModelData cmd = stack.get(DataComponents.CUSTOM_MODEL_DATA);
            if (cmd == null || cmd.floats().isEmpty()
                    || Float.compare(cmd.floats().getFirst(), customModelData.floatValue()) != 0) return false;
        }
        if (itemModel != null && !itemModel.equals(patched(stack, DataComponents.ITEM_MODEL))) return false;
        if (unbreakable != null && stack.has(DataComponents.UNBREAKABLE) != unbreakable) return false;
        if (durability != null && stack.getDamageValue() != durability) return false;
        if (hiddenFlags != null) {
            TooltipDisplay display = stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
            for (List<DataComponentType<?>> flag : hiddenFlags) {
                if (flag.stream().noneMatch(type -> !display.shows(type))) return false;
            }
        }
        if (enchantments != null && !hasEnchants(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY), enchantments)) return false;
        if (storedEnchants != null) {
            if (!stack.is(Items.ENCHANTED_BOOK)) return false;
            if (!hasEnchants(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY), storedEnchants)) return false;
        }
        if (rgb != null) {
            if (!stack.is(ItemTags.CAULDRON_CAN_REMOVE_DYE)) return false;
            if ((DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR) & 0xFFFFFF) != rgb) return false;
        }
        boolean potionItem = stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION)
                || stack.is(Items.LINGERING_POTION) || stack.is(Items.TIPPED_ARROW);
        PotionContents potion = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (potionColor != null) {
            if (!potionItem || potion.customColor().isEmpty()
                    || (potion.customColor().get() & 0xFFFFFF) != potionColor) return false;
        }
        if (basePotion != null) {
            if (!potionItem || potion.potion().isEmpty() || !potion.potion().get().is(basePotion)) return false;
        }
        if (potionEffects != null) {
            if (!potionItem) return false;
            for (EffectReq req : potionEffects) {
                boolean found = potion.customEffects().stream().anyMatch(e -> e.getEffect().is(req.effect())
                        && e.getAmplifier() >= req.amplifier() && e.getDuration() >= req.duration());
                if (!found) return false;
            }
        }
        if (bannerPatterns != null) {
            BannerPatternLayers layers = stack.get(DataComponents.BANNER_PATTERNS);
            if (layers == null || !(stack.getItem() instanceof net.minecraft.world.item.BannerItem)) return false;
            for (PatternReq req : bannerPatterns) {
                boolean found = layers.layers().stream().anyMatch(l -> l.color() == req.color() && l.pattern().is(req.pattern()));
                if (!found) return false;
            }
        }
        if (trimMaterial != null || trimPattern != null) {
            ArmorTrim trim = stack.get(DataComponents.TRIM);
            if (trim == null) return false;
            if (trimMaterial != null && !trim.material().is(trimMaterial)) return false;
            if (trimPattern != null && !trim.pattern().is(trimPattern)) return false;
        }
        if (skullOwner != null) {
            if (!stack.is(Items.PLAYER_HEAD)) return false;
            ResolvableProfile profile = stack.get(DataComponents.PROFILE);
            return profile != null && profile.name().map(skullOwner::equalsIgnoreCase).orElse(false);
        }
        return true;
    }

    private static boolean hasEnchants(ItemEnchantments actual, Map<ResourceKey<Enchantment>, Integer> required) {
        for (Map.Entry<ResourceKey<Enchantment>, Integer> req : required.entrySet()) {
            int level = 0;
            for (var entry : actual.entrySet()) {
                Holder<Enchantment> holder = entry.getKey();
                if (holder.is(req.getKey())) level = entry.getIntValue();
            }
            if (level <= 0 || level < req.getValue()) return false;
        }
        return true;
    }
}
