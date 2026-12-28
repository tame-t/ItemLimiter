<div align="center">

<img src="src/main/resources/assets/itemlimiter/icon.png" width="96" height="96" alt="ItemLimiter icon" />

![ItemLimiter Banner](docs/images/ItemLimiter-banner.png)

**Restrict and balance vanilla Minecraft for your SMP server, now on Fabric.**
Cooldowns, inventory caps, acquisition limits, and source blocking, all in simple YAML.

[![Fabric 26.2](https://img.shields.io/badge/Fabric-26.2-dbd0b4?style=flat-square)](https://fabricmc.net/)
[![Java 25](https://img.shields.io/badge/Java-25-orange?style=flat-square)](https://adoptium.net/)
[![Server-side](https://img.shields.io/badge/client-not%20required-success?style=flat-square)](#install)

</div>

> **This is a fork of [PanHaskins/ItemLimiter](https://github.com/PanHaskins/ItemLimiter)**, a Paper plugin,
> rewritten as a **Fabric mod for Minecraft 26.2** with a few new options.
> All credit for the original design, config format and docs goes to PanHaskins.
> This repo only contains the Fabric mod; the Paper plugin lives in the original repo.

---

## Three systems, one mod

<p align="center">
  <img src="docs/images/limited-cooldown.gif" width="390" height="320" alt="Cooldowns: delay reuse of tools, weapons and consumables" />
  <img src="docs/images/limited-inventory.gif" width="390" height="320" alt="Inventory limits: cap how many of an item a player can carry" />
  <img src="docs/images/limited-sources.gif" width="390" height="320" alt="Source blocking: disable crafting, trading, loot and other sources" />
</p>

Each item in `items.yml` picks any mix of the three. Leave out what you don't need.

## Also supported

- **Acquisition caps**: per-player and global limits, saved per world
- **Enchantment rules**: max level, per-item allowed enchantments, and per-source caps for villagers and the enchanting table
- **Potion rules**: level and duration caps; one entry covers splash, lingering, long and strong
- **World restrictions**: whitelist or blacklist per item
- **Exceptions**: per-rule bypass by permission or by item descriptor (named items, lore, custom model data…)
- **Formatting**: MiniMessage, gradients, hex and legacy `&` codes
- **Vanilla cooldown bar**: shown on the hotbar, no extra mod needed

## Install

1. Download the jar from this repo's Releases, or build it yourself (see [Building](#building)).
2. Put the jar and [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods/` folder.
   It's server-side only, so players don't need to install it. It also works in singleplayer.
3. Start the server once. The config is created in `config/itemlimiter/`.
4. Edit `config/itemlimiter/items.yml` and restart. Config is only read on startup; there is no reload command.

| | Version |
|---|---|
| **Minecraft** | 26.2 |
| **Fabric Loader** | 0.20.1+ |
| **Fabric API** | 0.161+ for 26.2 |
| **Java** | 25+ |

## Quick start

```yaml
# config/itemlimiter/items.yml
ENDER_PEARL:
  limit:
    in_inventory: 8
  cooldown:
    time: 60
    trigger:
      - THROW

TOTEM_OF_UNDYING:
  limit:
    in_inventory: 1

SHARPNESS_ENCHANT:
  max_level: 4
```

## New in this fork

### `allowed_enchantments` (per item)
Any enchantment not in the list is removed from that item only. Other items keep theirs.
```yaml
MACE:
  allowed_enchantments: [wind_burst, mending, unbreaking]
```
This applies to anvils, loot, trades and items players already have. The enchanting table also stops offering anything outside the list.

### `villager` and `enchanting_table` (per enchantment)
Each value is the highest level that source may give. `0` means never; leave the flag out for no limit.
```yaml
BREACH_ENCHANT:
  max_level: 0          # removed from loot, fishing, anvils and existing items
  villager: 0           # villagers / wandering traders never sell it
  enchanting_table: 0   # the enchanting table never offers it
```
- **Villagers:** new villagers roll a different trade instead. Existing villagers lose a matching trade when their trade screen is opened.
- **Enchanting table:** with `0` it never rolls the enchantment and picks something else. Any other number caps the level it gives.

### `notification.inventory_message_cooldown` (config.yml)
Sets the minimum seconds between repeated "item removed" and "you can only hold X more" messages. The default is `10`.

## Differences from the Paper plugin

| Paper plugin | Fabric port |
|---|---|
| MySQL / SQLite | JSON file per world (`<world>/itemlimiter_usage.json`) |
| Bukkit permissions | [fabric-permissions-api](https://github.com/lucko/fabric-permissions-api) (works with LuckPerms). Without a permissions mod, operators pass permission checks, the same as Bukkit's default |
| World names (`world_nether`) | Dimension ids (`the_nether`, `minecraft:the_end`). `world`, `world_nether` and `world_the_end` still work |
| PlaceholderAPI, PacketEvents | Not supported |
| Oraxen / Nexo / ItemsAdder / MMOItems / HeadDatabase materials | Not available on Fabric: they log a warning and never match. `basehead-` heads work |
| `in_inventory` left out = 0 (banned) | Left out = no limit, as the docs describe |

The port also fixes several issues from the original:
- three item-duplication bugs: partial pickup, the brewing-stand ingredient, and shift-clicking out of result slots
- shift-click crafting can no longer go past `per_player`

> **Gotcha:** a source in `blacklist_sources` only blocks when `limit.sources` is also set.
> Use `global: 0` to block it completely, as in the original plugin:
> ```yaml
> NETHERITE_CHESTPLATE:
>   blacklist_sources: [SMITHING]
>   limit:
>     in_inventory: 0
>     sources:
>       global: 0
> ```

## Documentation

The config format matches the original plugin, so its docs still apply (bar the differences above):

- [Items Configuration](docs/wiki-Items-Configuration.md): every option, explained
- [Sources & Triggers](docs/wiki-Sources-and-Triggers.md): all 13 sources and all 8 triggers
- [Enchantments & Potions](docs/wiki-Enchantments-and-Potions.md): level and duration caps
- [Exceptions](docs/wiki-Exceptions.md): per-rule bypass by permission or item descriptor
- [Item Format](docs/wiki-Item-Format.md): every field an item descriptor accepts
- [Messages](docs/wiki-Messages.md): MiniMessage, placeholders, notifications

`config/itemlimiter/examples.yml` shows every option with comments.

## Building

```sh
./gradlew build          # jar in build/libs/
./gradlew runGameTest    # in-game test suite (simulated players)
```
You need JDK 25. `gradle.properties` sets `org.gradle.java.home` to a local JDK path; change or remove that line on your machine.

## Credits

- Original plugin: **[PanHaskins/ItemLimiter](https://github.com/PanHaskins/ItemLimiter)**
- Fabric port and additions: **[tame-t](https://github.com/tame-t)**
