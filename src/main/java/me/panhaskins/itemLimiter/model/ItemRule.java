package me.panhaskins.itemLimiter.model;

import me.lucko.fabric.api.permissions.v0.Permissions;
import me.panhaskins.itemLimiter.data.ItemDescriptor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public record ItemRule(
        String key,
        Limits limit,
        Cooldown cooldown,
        Set<Sources> blacklist,
        Worlds worlds,
        Exception exception,
        Set<String> allowedEnchants
) {
    public ItemRule {
        allowedEnchants = allowedEnchants == null ? null : Set.copyOf(allowedEnchants);
        blacklist = blacklist.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(blacklist));
        if (exception == null) exception = Exception.NONE;
    }

    public record Limits(int inInventory, int perPlayer, int global) {}

    public record Cooldown(int seconds, Set<Trigger> triggers) {
        public Cooldown {
            triggers = triggers.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(triggers));
        }
    }

    /**
     * World names match the dimension id ({@code minecraft:the_nether}), its path ({@code the_nether})
     * or the Bukkit name of the vanilla dimensions ({@code world}, {@code world_nether}, {@code world_the_end}).
     */
    public record Worlds(boolean blacklist, Set<String> list) {
        public static final Worlds NONE = new Worlds(true, Set.of());

        public boolean appliesIn(String dimensionId) {
            if (list.isEmpty()) return true;
            String id = dimensionId.toLowerCase(Locale.ROOT);
            String path = id.substring(id.indexOf(':') + 1);
            String bukkit = switch (id) {
                case "minecraft:overworld" -> "world";
                case "minecraft:the_nether" -> "world_nether";
                case "minecraft:the_end" -> "world_the_end";
                default -> path;
            };
            boolean inList = list.contains(id) || list.contains(path) || list.contains(bukkit);
            return blacklist != inList;
        }
    }

    /**
     * Bypass for the parent rule: a player holding any permission, or a stack matching any descriptor,
     * skips the whole rule. Unset permissions default to operators, like Bukkit.
     */
    public record Exception(List<String> permissions, List<ItemDescriptor> items) {
        public static final Exception NONE = new Exception(List.of(), List.of());

        public Exception {
            permissions = List.copyOf(permissions);
            items = List.copyOf(items);
        }

        public boolean isEmpty() { return permissions.isEmpty() && items.isEmpty(); }

        public boolean playerHasBypassPermission(ServerPlayer player) {
            if (player == null) return false;
            for (String perm : permissions) {
                if (Permissions.check(player, perm, 1)) return true;
            }
            return false;
        }

        public boolean appliesTo(ServerPlayer player, ItemStack stack) {
            if (isEmpty()) return false;
            if (playerHasBypassPermission(player)) return true;
            if (stack != null) {
                for (ItemDescriptor desc : items) {
                    if (desc.matches(stack)) return true;
                }
            }
            return false;
        }
    }

    /** {@code allowed_enchantments}: when set, any other enchantment is removed from this item. */
    public boolean allowsEnchant(String enchantKey) {
        return allowedEnchants == null || allowedEnchants.contains(enchantKey);
    }

    public boolean isSourceBlocked(Sources source) {
        return blacklist.contains(source);
    }

    public boolean shouldTriggerCooldown(Trigger trigger) {
        return cooldown.triggers().contains(trigger) && cooldown.seconds() > 0;
    }
}
