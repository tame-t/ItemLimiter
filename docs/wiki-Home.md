# ItemLimiter Wiki

Welcome to the ItemLimiter wiki! Here you can learn how to set up and use the mod.

## Requirements

| Requirement | Version | Notes |
|-------------|---------|-------|
| **Minecraft** | 26.2 | Fabric, server-side only (players don't need it) |
| **Fabric Loader** | 0.20.1+ | |
| [**Fabric API**](https://modrinth.com/mod/fabric-api) | 0.161+ for 26.2 | Required |
| **Java** | 25+ | |
| [**LuckPerms**](https://luckperms.net/) or another permissions mod | Any | *Optional* — for `exception.permission` |

## Installation

1. Download the latest JAR from this repo's Releases
2. Put the JAR and Fabric API into your server's `mods/` folder
3. Start or restart the server
4. The mod creates four files in `config/itemlimiter/`:
   - `items.yml` — your item rules (starts with a few examples)
   - `config.yml` — notification and source name settings
   - `messages.yml` — messages shown to players
   - `examples.yml` — example configs to help you (not used by the mod)
5. Open `examples.yml` to see all options, then edit `items.yml` to add your rules
6. Restart the server to apply changes

### Quick Example

```yaml
# items.yml
ENDER_PEARL:
  cooldown:
    time: 30
    trigger:
      - THROW
```

This adds a 30-second cooldown after throwing an Ender Pearl.

Usage counters (`limit.sources`) are saved per world in `<world>/itemlimiter_usage.json`.

## How the Mod Works

ItemLimiter has three systems. You can use them together or separately for each item:

| System | What it does | Config key |
|--------|-------------|------------|
| **Source Blocking** | Stops players from getting items in certain ways | `blacklist_sources` |
| **Limits** | Sets how many items a player can have or get | `limit` |
| **Cooldowns** | Adds a wait time between item uses | `cooldown` |

These three systems run in order:

1. **Sources** — Checks crafting, trading, loot, etc. Blocks items from blocked sources.
2. **Inventory** — Checks inventory on pickup, click, close, and join. Removes items over the limit.
3. **Triggers** — Checks player actions like attack, throw, eat, etc. Starts cooldowns.

You can use any system alone. For example, you can add cooldowns without limits, or limits without source blocking.

## Pages

- **[Items Configuration](Items-Configuration)** — How to edit `items.yml`
- **[Sources & Triggers](Sources-and-Triggers)** — All item sources and cooldown triggers
- **[Enchantments & Potions](Enchantments-and-Potions)** — How to restrict enchantments and potions
- **[Exceptions](Exceptions)** — Bypass rules by permission or item match
- **[Item Format](Item-Format)** — Every field an item descriptor accepts
- **[Messages](Messages)** — How to change player messages
