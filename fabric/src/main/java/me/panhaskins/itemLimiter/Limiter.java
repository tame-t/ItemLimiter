package me.panhaskins.itemLimiter;

import me.panhaskins.itemLimiter.data.ConfigItems;
import me.panhaskins.itemLimiter.data.UsageTracker;
import me.panhaskins.itemLimiter.model.EnchantRestriction;
import me.panhaskins.itemLimiter.model.ItemRule;
import me.panhaskins.itemLimiter.model.PotionRestriction;
import me.panhaskins.itemLimiter.model.Sources;
import me.panhaskins.itemLimiter.model.Trigger;
import me.panhaskins.itemLimiter.util.Messager;
import me.panhaskins.itemLimiter.util.Yaml;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/** All restriction logic (Bukkit listeners of the Paper build), called from the mixins. */
public final class Limiter {
    private Limiter() {}

    private static final long MESSAGE_THROTTLE_NANOS = TimeUnit.SECONDS.toNanos(2);

    static MinecraftServer server;
    static ConfigItems items;
    static UsageTracker usage;
    static Yaml config;
    private static String blockedMsg, craftingWarningMsg, inventoryLimitMsg, inventoryWarningMsg, cooldownMsg;
    private static Map<Integer, String> notifyMessages = Map.of();
    private static String alwaysMessage;

    /** "uuid:kind" -> last time that inventory message was sent to the player. */
    private static final Map<String, Long> pickupMessageTimes = new ConcurrentHashMap<>();
    private static long inventoryMessageCooldownMs = 10_000L;
    /** player -> rule key -> {start nanoTime, start server tick} */
    private static final Map<UUID, Map<String, long[]>> cooldowns = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<String, Long>> cooldownMessageTimes = new ConcurrentHashMap<>();
    private static final Queue<Runnable> nextTick = new ConcurrentLinkedQueue<>();

    /** Set while a shear() call runs: the shearing player, or null for a dispenser. */
    public static int shearDepth;
    public static ServerPlayer shearPlayer;
    /** Set while a player interacts with an entity (who is shearing). */
    public static ServerPlayer interactingPlayer;
    /** > 0 while an effect is applied by a cause the Paper build ignored (drink, splash, command, beacon, conduit). */
    public static int uncappedEffectDepth;
    /** The item a player is finishing eating/drinking (exception source for FOOD effects). */
    public static ItemStack consumingStack;

    static void load(MinecraftServer srv, ConfigItems parsedItems, UsageTracker tracker, Yaml cfg, Yaml msgs) {
        server = srv;
        items = parsedItems;
        usage = tracker;
        config = cfg;
        blockedMsg = msgs.getString("loot.blocked", "Loot blocked");
        craftingWarningMsg = msgs.getString("crafting.limit_warning", "");
        inventoryLimitMsg = msgs.getString("inventory.limit_reached", "Restricted item removed");
        inventoryWarningMsg = msgs.getString("inventory.limit_warning", "");
        cooldownMsg = msgs.getString("inventory.cooldown", "Please wait %seconds%s before using this item.");
        inventoryMessageCooldownMs = Math.max(0, cfg.getInt("notification.inventory_message_cooldown", 10)) * 1000L;

        Map<Integer, String> map = new HashMap<>();
        String always = null;
        Yaml notify = cfg.getSection("notification.sources");
        if (notify != null) {
            for (String k : notify.getKeys()) {
                if (k.equalsIgnoreCase("always")) {
                    always = notify.getString(k);
                } else {
                    try {
                        String m = notify.getString(k);
                        if (m != null) map.put(Integer.parseInt(k), m);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        notifyMessages = map;
        alwaysMessage = always;
    }

    static void unload() {
        server = null;
        items = null;
        usage = null;
        nextTick.clear();
        cooldowns.clear();
        cooldownMessageTimes.clear();
        pickupMessageTimes.clear();
    }

    public static boolean active() { return items != null; }

    // ---------- scheduling / sync ----------

    public static void runNextTick(Runnable task) { nextTick.add(task); }

    static void tick() {
        for (Runnable task; (task = nextTick.poll()) != null; ) {
            try {
                task.run();
            } catch (Exception e) {
                ItemLimiter.LOGGER.error("ItemLimiter task failed", e);
            }
        }
    }

    /** Re-sends the open menu so client-side predictions are corrected. */
    public static void resync(ServerPlayer player) {
        runNextTick(() -> {
            if (!player.hasDisconnected()) player.containerMenu.sendAllDataToRemote();
        });
    }

    static void forgetPlayer(UUID id) {
        pickupMessageTimes.keySet().removeIf(k -> k.startsWith(id + ":"));
        cooldowns.remove(id);
        cooldownMessageTimes.remove(id);
    }

    private static void send(ServerPlayer player, String msg) {
        if (player != null && msg != null && !msg.isEmpty()) player.sendSystemMessage(Messager.translate(msg));
    }

    private static String dim(Level level) {
        return level.dimension().identifier().toString();
    }

    private static boolean appliesIn(ItemRule rule, ServerPlayer player) {
        return rule.worlds().appliesIn(dim(player.level()));
    }

    // ---------- sources (SourceListener#processItem) ----------

    public static boolean processItem(ItemStack stack, Sources source, ServerPlayer player, boolean recordUsage) {
        return processItem(stack, source, player, recordUsage, null, null);
    }

    /**
     * Validates and optionally records acquisition of {@code stack} from {@code source}.
     * Returns {@code true} when the item must be blocked. May cap enchants/potion effects on {@code stack}.
     *
     * <p>blacklist_sources define the baseline ban; when a source is blacklisted, {@code limit.sources}
     * per_player/global act as allowances (0 = none, negative = unlimited). Non-blacklisted sources ignore them.
     */
    public static boolean processItem(ItemStack stack, Sources source, ServerPlayer player, boolean recordUsage,
                                      ServerLevel blockLevel, BlockPos blockPos) {
        if (!active() || stack == null || stack.isEmpty()) return false;

        ItemRule rule = items.getItem(stack).orElse(null);
        if (rule != null && player != null && !appliesIn(rule, player)) rule = null;
        if (rule != null && player == null && blockLevel != null && !rule.worlds().appliesIn(dim(blockLevel))) rule = null;

        // _ENCHANT caps have their own exceptions; run them before the parent rule's bypass.
        capEnchantments(stack, player);

        if (rule != null && rule.exception().appliesTo(player, stack)) return false;

        boolean blockedByConfig = rule != null && rule.isSourceBlocked(source);
        if (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)) {
            PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            if (isPotionOverLimit(contents)) return true;
            List<MobEffectInstance> custom = new ArrayList<>(contents.customEffects());
            if (contents.potion().isPresent()) {
                List<MobEffectInstance> base = contents.potion().get().value().getEffects();
                if (!base.isEmpty()) capPotionEffect(custom, base.getFirst());
            }
            for (MobEffectInstance e : List.copyOf(custom)) capPotionEffect(custom, e);
            if (!custom.equals(contents.customEffects())) {
                stack.set(DataComponents.POTION_CONTENTS,
                        new PotionContents(contents.potion(), contents.customColor(), custom, contents.customName()));
            }
        }

        if (rule == null || !blockedByConfig) return false;

        int globalLimit = rule.limit().global();
        int playerLimit = rule.limit().perPlayer();
        if (globalLimit == 0 || playerLimit == 0) return true;
        if (globalLimit > 0 && (playerLimit < 0 || playerLimit > globalLimit)) playerLimit = globalLimit;

        if (!recordUsage) {
            if (player != null && playerLimit > 0
                    && usage.getPlayerUsage(player.getUUID(), rule.key(), "sources") >= playerLimit) return true;
            return globalLimit > 0 && usage.getGlobalUsage(rule.key(), "sources") >= globalLimit;
        }

        if (player != null && playerLimit > 0
                && !usage.tryIncrement(player.getUUID(), rule.key(), "sources", playerLimit)) return true;
        if (globalLimit > 0 && !usage.tryIncrement(UsageTracker.GLOBAL_UUID, rule.key(), "sources", globalLimit)) {
            if (player != null) usage.decrementCache(player.getUUID(), rule.key(), "sources");
            return true;
        }

        String sourceName = config.getString("sources." + source.name().toLowerCase(Locale.ROOT), source.name());
        if (player != null && playerLimit > 0) {
            int remaining = playerLimit - usage.getPlayerUsage(player.getUUID(), rule.key(), "sources");
            if (remaining > 0 && !craftingWarningMsg.isEmpty()) {
                send(player, craftingWarningMsg.replace("%remaining%", String.valueOf(remaining)).replace("%item%", rule.key()));
            }
            String warn = notifyMessages.getOrDefault(remaining, alwaysMessage);
            if (warn != null) {
                BlockPos pos = player.blockPosition();
                broadcast(warn.replace("%player%", player.getGameProfile().name())
                        .replace("%item%", rule.key())
                        .replace("%source_name%", sourceName)
                        .replace("%left_sources%", String.valueOf(remaining)), pos);
            }
        } else if (blockPos != null) {
            int remaining = globalLimit > 0 ? globalLimit - usage.getGlobalUsage(rule.key(), "sources") : -1;
            String warn = remaining >= 0 ? notifyMessages.getOrDefault(remaining, alwaysMessage) : alwaysMessage;
            if (warn != null) {
                broadcast(warn.replace("%player%", config.getString("placeholders.unknown_player", "Someone"))
                        .replace("%item%", rule.key())
                        .replace("%source_name%", sourceName)
                        .replace("%left_sources%", remaining >= 0 ? String.valueOf(remaining) : "∞"), blockPos);
            }
        }
        return false;
    }

    private static void broadcast(String msg, BlockPos pos) {
        msg = msg.replace("%x%", String.valueOf(pos.getX()))
                .replace("%y%", String.valueOf(pos.getY()))
                .replace("%z%", String.valueOf(pos.getZ()));
        server.getPlayerList().broadcastSystemMessage(Messager.translate(msg), false);
    }

    public static void sendBlocked(ServerPlayer player) { send(player, blockedMsg); }

    /** Replaces the custom effect of the same type with a capped copy when it exceeds the configured caps. */
    private static void capPotionEffect(List<MobEffectInstance> custom, MobEffectInstance effect) {
        items.getPotionRestriction(effect.getEffect()).ifPresent(restriction -> {
            if (restriction.maxLevel() <= 0) {
                custom.removeIf(e -> e.getEffect().equals(effect.getEffect()));
                return;
            }
            int level = effect.getAmplifier() + 1;
            int duration = effect.getDuration();
            int cappedLevel = Math.min(level, restriction.maxLevel());
            int maxTicks = restriction.maxDuration() * 20;
            int cappedDuration = maxTicks > 0 && duration > maxTicks ? maxTicks : duration;
            if (cappedLevel != level || cappedDuration != duration) {
                custom.removeIf(e -> e.getEffect().equals(effect.getEffect()));
                custom.add(new MobEffectInstance(effect.getEffect(), cappedDuration, cappedLevel - 1));
            }
        });
    }

    private static boolean isPotionOverLimit(PotionContents contents) {
        if (contents.potion().isPresent()) {
            for (MobEffectInstance e : contents.potion().get().value().getEffects()) {
                if (isEffectOverLimit(e.getEffect(), e.getAmplifier() + 1)) return true;
            }
        }
        for (MobEffectInstance e : contents.customEffects()) {
            if (isEffectOverLimit(e.getEffect(), e.getAmplifier() + 1)) return true;
        }
        return false;
    }

    private static boolean isEffectOverLimit(Holder<MobEffect> effect, int level) {
        Optional<PotionRestriction> restriction = items.getPotionRestriction(effect);
        if (restriction.isEmpty()) return false;
        int max = restriction.get().maxLevel();
        return max <= 0 || level > max;
    }

    // ---------- enchant caps (ItemUtils) ----------

    private static boolean hasEnchantBypass(ServerPlayer player, String enchantKey, ItemStack stack) {
        return items.getItem(enchantKey).map(rule -> rule.exception().appliesTo(player, stack)).orElse(false);
    }

    /** The item's own rule when it restricts which enchantments it may carry (allowed_enchantments). */
    private static ItemRule enchantWhitelist(ItemStack stack, ServerPlayer player) {
        ItemRule rule = items.getItem(stack).orElse(null);
        if (rule == null || rule.allowedEnchants() == null) return null;
        if (player != null && !appliesIn(rule, player)) return null;
        if (rule.exception().appliesTo(player, stack)) return null;
        return rule;
    }

    /** False when the target item's allowed_enchantments list excludes this enchantment. */
    public static boolean enchantAllowedOn(ItemStack target, Holder<Enchantment> enchant, ServerPlayer player) {
        if (!active()) return true;
        ItemRule rule = enchantWhitelist(target, player);
        return rule == null || rule.allowsEnchant(ConfigItems.enchantKey(enchant));
    }

    /** True if any enchant (stored on books, regular otherwise) is over its max_level. Read-only. */
    public static boolean hasOverLimitEnchant(ItemStack stack, ServerPlayer player) {
        if (!active() || stack == null || stack.isEmpty()) return false;
        DataComponentType<ItemEnchantments> type = stack.is(Items.ENCHANTED_BOOK)
                ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS;
        ItemRule whitelist = enchantWhitelist(stack, player);
        for (var entry : stack.getOrDefault(type, ItemEnchantments.EMPTY).entrySet()) {
            String key = ConfigItems.enchantKey(entry.getKey());
            if (whitelist != null && !whitelist.allowsEnchant(key)) return true;
            if (hasEnchantBypass(player, key, stack)) continue;
            int max = items.getEnchantRestriction(key).map(EnchantRestriction::maxLevel).orElse(-1);
            if (max >= 0 && (max == 0 || entry.getIntValue() > max)) return true;
        }
        return false;
    }

    /** Lowers or removes enchants over their max_level (regular enchants, plus stored ones on books). */
    public static void capEnchantments(ItemStack stack, ServerPlayer player) {
        if (!active() || stack == null || stack.isEmpty()) return;
        capEnchantments(stack, player, DataComponents.ENCHANTMENTS);
        if (stack.is(Items.ENCHANTED_BOOK)) capEnchantments(stack, player, DataComponents.STORED_ENCHANTMENTS);
    }

    private static void capEnchantments(ItemStack stack, ServerPlayer player, DataComponentType<ItemEnchantments> type) {
        ItemEnchantments current = stack.get(type);
        if (current == null || current.isEmpty()) return;
        ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(current);
        boolean changed = false;
        ItemRule whitelist = type == DataComponents.ENCHANTMENTS ? enchantWhitelist(stack, player) : null;
        for (var entry : current.entrySet()) {
            Holder<Enchantment> enchant = entry.getKey();
            String key = ConfigItems.enchantKey(enchant);
            if (whitelist != null && !whitelist.allowsEnchant(key)) {
                mutable.set(enchant, 0);
                changed = true;
                continue;
            }
            if (hasEnchantBypass(player, key, stack)) continue;
            int max = items.getEnchantRestriction(key).map(EnchantRestriction::maxLevel).orElse(-1);
            if (max < 0) continue;
            if (max == 0 || entry.getIntValue() > max) {
                mutable.set(enchant, Math.max(max, 0));
                changed = true;
            }
        }
        if (changed) stack.set(type, mutable.toImmutable());
    }

    /** Level cap for enchanting-table offers of this enchant, -1 for none. */
    public static int tableCap(Holder<Enchantment> enchant) {
        return items.getEnchantRestriction(ConfigItems.enchantKey(enchant)).map(EnchantRestriction::tableCap).orElse(-1);
    }

    /** True when the enchanting table must never offer {@code enchant} for {@code target}. */
    public static boolean tableExcludes(ServerPlayer player, Holder<Enchantment> enchant, ItemStack target) {
        if (!active() || enchantBypass(player, enchant, target)) return false;
        return tableCap(enchant) == 0 || !enchantAllowedOn(target, enchant, player);
    }

    /** True when a villager trade result carries an enchant above its {@code villager} cap. */
    public static boolean villagerBlocks(ItemStack result) {
        if (!active() || result == null || result.isEmpty()) return false;
        for (DataComponentType<ItemEnchantments> type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
            for (var entry : result.getOrDefault(type, ItemEnchantments.EMPTY).entrySet()) {
                int cap = items.getEnchantRestriction(ConfigItems.enchantKey(entry.getKey()))
                        .map(EnchantRestriction::villager).orElse(-1);
                if (cap >= 0 && entry.getIntValue() > cap) return true;
            }
        }
        return false;
    }

    public static Optional<EnchantRestriction> enchantRestriction(String key) {
        return items.getEnchantRestriction(key);
    }

    public static boolean enchantBypass(ServerPlayer player, Holder<Enchantment> enchant, ItemStack target) {
        return hasEnchantBypass(player, ConfigItems.enchantKey(enchant), target);
    }

    /** True when ENCHANTING is blacklisted for this _ENCHANT rule and its allowance is used up. */
    public static boolean isEnchantLimitReached(ServerPlayer player, String enchantKey) {
        ItemRule rule = items.getItem(enchantKey).orElse(null);
        if (rule == null || !appliesIn(rule, player)) return false;
        if (rule.exception().appliesTo(player, null)) return false;
        if (!rule.isSourceBlocked(Sources.ENCHANTING)) return false;
        int playerLimit = rule.limit().perPlayer();
        int globalLimit = rule.limit().global();
        if (playerLimit == 0 || globalLimit == 0) return true;
        if (globalLimit > 0 && (playerLimit < 0 || playerLimit > globalLimit)) playerLimit = globalLimit;
        if (playerLimit > 0 && usage.getPlayerUsage(player.getUUID(), rule.key(), "sources") >= playerLimit) return true;
        return globalLimit > 0 && usage.getGlobalUsage(rule.key(), "sources") >= globalLimit;
    }

    public static ItemStack enchantedBook(Holder<Enchantment> enchant, int level) {
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        stored.set(enchant, level);
        book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
        return book;
    }

    // ---------- inventory limits (InventoryListener) ----------

    public static int countItems(ServerPlayer player, ItemRule target, int stopAt) {
        Inventory inv = player.getInventory();
        int count = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack invStack = inv.getItem(i);
            if (invStack.isEmpty()) continue;
            ItemRule rule = items.getItem(invStack).orElse(null);
            if (rule == null || !rule.key().equals(target.key())) continue;
            if (target.exception().appliesTo(player, invStack)) continue;
            count += invStack.getCount();
            if (stopAt > 0 && count >= stopAt) return count;
        }
        return count;
    }

    /** True if the in_inventory cap is already reached, or would be exceeded by {@code incoming}. Read-only. */
    public static boolean wouldExceedInventory(ServerPlayer player, ItemStack incoming) {
        ItemRule rule = items.getItem(incoming).orElse(null);
        if (rule == null || !appliesIn(rule, player) || rule.exception().appliesTo(player, incoming)) return false;
        int limit = rule.limit().inInventory();
        if (limit < 0) return false;
        return countItems(player, rule, limit) + incoming.getCount() > limit;
    }

    public static void sendInventoryLimit(ServerPlayer player) { sendPickupMessage(player); }

    /**
     * Checks an item about to enter the player's inventory. Returns {@code true} to cancel the action.
     * With {@code allowPartial}, the allowed part is moved straight into the inventory and {@code stack} shrinks.
     */
    public static boolean handleIncomingItem(ServerPlayer player, ItemStack stack, boolean allowPartial) {
        if (!active() || stack.isEmpty()) return false;
        capEnchantments(stack, player);
        ItemRule rule = items.getItem(stack).orElse(null);
        if (rule == null || !appliesIn(rule, player) || rule.exception().appliesTo(player, stack)) return false;
        int limit = rule.limit().inInventory();
        if (limit < 0) return false;
        if (limit == 0) {
            sendPickupMessage(player);
            return true;
        }
        int allowed = limit - countItems(player, rule, limit);
        if (allowed <= 0) {
            sendPickupMessage(player);
            return true;
        }
        if (stack.getCount() > allowed) {
            if (allowPartial) {
                ItemStack part = stack.copyWithCount(allowed);
                player.getInventory().add(part);
                stack.shrink(allowed - part.getCount());
            }
            sendPickupMessage(player);
            return true;
        }
        if (!inventoryWarningMsg.isEmpty()) {
            int remaining = allowed - stack.getCount();
            if (remaining > 0) {
                throttled(player, "warn:" + rule.key(),
                        inventoryWarningMsg.replace("%remaining%", String.valueOf(remaining)).replace("%item%", rule.key()));
            }
        }
        return false;
    }

    /** ItemEntity pickup: shrinks the entity when only part of it fits under the cap. */
    public static boolean handlePickup(ServerPlayer player, ItemEntity entity) {
        ItemStack stack = entity.getItem();
        int before = stack.getCount();
        boolean cancel = handleIncomingItem(player, stack, true);
        if (stack.getCount() != before) {
            if (stack.isEmpty()) entity.discard();
            else entity.setItem(stack.copy());
        }
        return cancel;
    }

    /**
     * Enforces in_inventory caps on the whole inventory. 0 bans the item, negative is unlimited.
     * Extras go back to {@code returnTo} when given (and it has room), otherwise they are dropped.
     */
    public static void checkInventory(ServerPlayer player, Container returnTo) {
        if (!active() || player.hasDisconnected()) return;
        Inventory inv = player.getInventory();
        Map<String, Integer> kept = new HashMap<>();
        List<ItemStack> extras = new ArrayList<>();

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            capEnchantments(stack, player);
            ItemRule rule = items.getItem(stack).orElse(null);
            if (rule == null || !appliesIn(rule, player) || rule.exception().appliesTo(player, stack)) continue;
            int limit = rule.limit().inInventory();
            if (limit < 0) continue;
            int allowed = limit - kept.getOrDefault(rule.key(), 0);
            if (allowed <= 0) {
                extras.add(stack);
                inv.setItem(i, ItemStack.EMPTY);
                continue;
            }
            if (stack.getCount() > allowed) {
                extras.add(stack.split(stack.getCount() - allowed));
            }
            kept.merge(rule.key(), stack.getCount(), Integer::sum);
        }

        for (ItemStack extra : extras) {
            ItemStack left = returnTo != null ? HopperBlockEntity.addItem(null, returnTo, extra, null) : extra;
            if (!left.isEmpty()) {
                ItemEntity drop = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), left);
                drop.setPickUpDelay(10);
                player.level().addFreshEntity(drop);
            }
        }
        if (!extras.isEmpty()) sendPickupMessage(player);
    }

    private static void sendPickupMessage(ServerPlayer player) {
        throttled(player, "limit", inventoryLimitMsg);
    }

    /** Sends {@code msg} at most once per notification.inventory_message_cooldown seconds for this player and kind. */
    private static void throttled(ServerPlayer player, String kind, String msg) {
        long now = System.currentTimeMillis();
        String key = player.getUUID() + ":" + kind;
        Long last = pickupMessageTimes.get(key);
        if (last != null && now - last < inventoryMessageCooldownMs) return;
        pickupMessageTimes.put(key, now);
        send(player, msg);
    }

    // ---------- cooldowns (TriggerListener) ----------

    /** Returns {@code true} when the action must be cancelled because the item is on cooldown. */
    public static boolean handleUse(ServerPlayer player, ItemStack stack, Trigger trigger) {
        if (!active() || stack == null || stack.isEmpty()) return false;
        ItemRule rule = items.getItem(stack).orElse(null);
        if (rule == null || !appliesIn(rule, player)) return false;
        if (rule.exception().appliesTo(player, stack)) return false;
        if (!rule.shouldTriggerCooldown(trigger)) return false;

        long now = System.nanoTime();
        int tick = server.getTickCount();
        long cooldownNanos = TimeUnit.SECONDS.toNanos(rule.cooldown().seconds());
        Map<String, long[]> map = cooldowns.computeIfAbsent(player.getUUID(), k -> new ConcurrentHashMap<>());
        long[] last = map.get(rule.key());
        if (last != null && now - last[0] < cooldownNanos) {
            // One click can fire several triggers in the same tick (use-on-block then use-item, sweep hits).
            if (last[1] == tick) return false;
            long remainingSec = (cooldownNanos - (now - last[0])) / 1_000_000_000L + 1;
            sendThrottledCooldown(player, rule.key(), remainingSec);
            return true;
        }
        map.put(rule.key(), new long[]{now, tick});

        // Applied after this tick so vanilla's own short cooldowns (ender pearl) don't overwrite it.
        ItemStack group = stack.copy();
        int ticks = rule.cooldown().seconds() * 20;
        runNextTick(() -> {
            if (!player.hasDisconnected()) player.getCooldowns().addCooldown(group, ticks);
        });
        return false;
    }

    private static void sendThrottledCooldown(ServerPlayer player, String ruleKey, long remainingSec) {
        Map<String, Long> msgMap = cooldownMessageTimes.computeIfAbsent(player.getUUID(), k -> new ConcurrentHashMap<>());
        long now = System.nanoTime();
        Long last = msgMap.get(ruleKey);
        if (last != null && now - last < MESSAGE_THROTTLE_NANOS) return;
        msgMap.put(ruleKey, now);
        send(player, cooldownMsg.replace("%seconds%", String.valueOf(remainingSec)));
    }

    // ---------- potion effects (PotionEffectListener) ----------

    /** Returns the effect to apply: {@code incoming}, a capped copy, or {@code null} to block it. */
    public static MobEffectInstance capEffect(ServerPlayer player, MobEffectInstance incoming) {
        if (!active() || uncappedEffectDepth > 0) return incoming;
        PotionRestriction restriction = items.getPotionRestriction(incoming.getEffect()).orElse(null);
        if (restriction == null) return incoming;
        ItemStack source = consumingStack;
        boolean bypass = items.getItem(restriction.name()).map(rule -> rule.exception().appliesTo(player, source)).orElse(false);
        if (bypass) return incoming;
        if (restriction.maxLevel() <= 0) return null;

        int level = incoming.getAmplifier() + 1;
        int duration = incoming.getDuration();
        int cappedLevel = Math.min(level, restriction.maxLevel());
        int maxTicks = restriction.maxDuration() * 20;
        int cappedDuration = maxTicks > 0 && duration > maxTicks ? maxTicks : duration;
        if (cappedLevel == level && cappedDuration == duration) return incoming;
        return new MobEffectInstance(incoming.getEffect(), cappedDuration, cappedLevel - 1,
                incoming.isAmbient(), incoming.isVisible(), incoming.showIcon());
    }
}
