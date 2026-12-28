package me.panhaskins.itemLimiter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.panhaskins.itemLimiter.Limiter;
import me.panhaskins.itemLimiter.model.EnchantRestriction;
import me.panhaskins.itemLimiter.model.Sources;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.stream.Stream;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * PrepareItemEnchantEvent: offers are capped to max_level, blocked offers cost 999 and are refused.
 * EnchantItemEvent: blocked secondary enchants are dropped, a blocked primary (the shown clue) cancels.
 */
@Mixin(EnchantmentMenu.class)
public abstract class EnchantmentMenuMixin extends AbstractContainerMenu {
    @Shadow @Final private Container enchantSlots;
    @Shadow @Final public int[] costs;
    @Shadow @Final public int[] enchantClue;
    @Shadow @Final public int[] levelClue;

    @Unique private final Set<Integer> itemlimiter$cancelled = new HashSet<>();
    @Unique private @Nullable ServerPlayer itemlimiter$clicker;

    protected EnchantmentMenuMixin(MenuType<?> type, int id) {
        super(type, id);
    }

    @Unique
    private @Nullable ServerPlayer itemlimiter$viewer() {
        for (Slot slot : this.slots) {
            if (slot.container instanceof Inventory inv) return inv.player instanceof ServerPlayer sp ? sp : null;
        }
        return null;
    }

    @Inject(method = "slotsChanged", at = @At("TAIL"))
    private void itemlimiter$prepare(Container container, CallbackInfo ci) {
        if (container != enchantSlots || !Limiter.active()) return;
        ServerPlayer player = itemlimiter$viewer();
        if (player == null) return;
        itemlimiter$cancelled.clear();
        ItemStack item = enchantSlots.getItem(0);
        if (item.isEmpty()) return;

        if (Limiter.processItem(item, Sources.ENCHANTING, player, false)) {
            for (int i = 0; i < 3; i++) {
                costs[i] = 0;
                enchantClue[i] = -1;
                levelClue[i] = -1;
            }
            broadcastChanges();
            return;
        }
        IdMap<Holder<Enchantment>> ids = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap();
        for (int slot = 0; slot < 3; slot++) {
            if (costs[slot] <= 0 || enchantClue[slot] < 0) continue;
            Holder<Enchantment> clue = ids.byId(enchantClue[slot]);
            if (clue == null || Limiter.enchantBypass(player, clue, item)) continue;
            String key = me.panhaskins.itemLimiter.data.ConfigItems.enchantKey(clue);
            int cap = Limiter.tableCap(clue);
            int maxLevel = cap < 0 ? Integer.MAX_VALUE : cap;
            if (maxLevel <= 0 || Limiter.isEnchantLimitReached(player, key) || !Limiter.enchantAllowedOn(item, clue, player)) {
                costs[slot] = 999;
                itemlimiter$cancelled.add(slot);
            } else if (levelClue[slot] > maxLevel) {
                levelClue[slot] = maxLevel;
            }
        }
        broadcastChanges();
    }

    @WrapMethod(method = "clickMenuButton")
    private boolean itemlimiter$enchant(Player player, int buttonId, Operation<Boolean> original) {
        if (!(player instanceof ServerPlayer sp) || !Limiter.active()) return original.call(player, buttonId);
        if (itemlimiter$cancelled.contains(buttonId)) return false;
        if (Limiter.processItem(enchantSlots.getItem(0), Sources.ENCHANTING, sp, false)) return false;
        itemlimiter$clicker = sp;
        try {
            return original.call(player, buttonId);
        } finally {
            itemlimiter$clicker = null;
        }
    }

    /** Banned enchants (enchanting_table: 0, max_level: 0, not in the item's allowed_enchantments) are never rolled. */
    @ModifyArg(method = "getEnchantmentList", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;selectEnchantment(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/item/ItemStack;ILjava/util/stream/Stream;)Ljava/util/List;"))
    private Stream<Holder<Enchantment>> itemlimiter$pool(Stream<Holder<Enchantment>> pool, @Local(argsOnly = true) ItemStack target) {
        ServerPlayer player = itemlimiter$clicker != null ? itemlimiter$clicker : itemlimiter$viewer();
        if (player == null || !Limiter.active()) return pool;
        return pool.filter(e -> !Limiter.tableExcludes(player, e, target));
    }

    @Inject(method = "getEnchantmentList", at = @At("RETURN"), cancellable = true)
    private void itemlimiter$filter(RegistryAccess access, ItemStack target, int slot, int cost,
                                    CallbackInfoReturnable<List<EnchantmentInstance>> cir) {
        if (!Limiter.active() || cir.getReturnValue().isEmpty()) return;
        ServerPlayer player = itemlimiter$clicker != null ? itemlimiter$clicker : itemlimiter$viewer();
        if (player == null) return;
        boolean clicking = itemlimiter$clicker != null;
        Holder<Enchantment> primary = clicking && enchantClue[slot] >= 0
                ? access.lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap().byId(enchantClue[slot]) : null;

        List<EnchantmentInstance> out = new ArrayList<>();
        List<EnchantmentInstance> toRecord = new ArrayList<>();
        for (EnchantmentInstance inst : cir.getReturnValue()) {
            if (Limiter.enchantBypass(player, inst.enchantment(), target)) {
                out.add(inst);
                continue;
            }
            int max = Limiter.tableCap(inst.enchantment());
            int level = max > 0 ? Math.min(inst.level(), max) : inst.level();
            EnchantmentInstance capped = level == inst.level() ? inst : new EnchantmentInstance(inst.enchantment(), level);
            if (clicking) {
                boolean blocked = max == 0 || !Limiter.enchantAllowedOn(target, inst.enchantment(), player)
                        || Limiter.processItem(Limiter.enchantedBook(inst.enchantment(), level),
                        Sources.ENCHANTING, player, false);
                if (blocked) {
                    if (inst.enchantment().equals(primary)) {
                        cir.setReturnValue(List.of());
                        return;
                    }
                    continue;
                }
                toRecord.add(capped);
            }
            out.add(capped);
        }
        if (clicking && !out.isEmpty()) {
            for (EnchantmentInstance inst : toRecord) {
                Limiter.processItem(Limiter.enchantedBook(inst.enchantment(), inst.level()), Sources.ENCHANTING, player, true);
            }
            Limiter.processItem(target.copy(), Sources.ENCHANTING, player, true);
        }
        cir.setReturnValue(out);
    }
}
