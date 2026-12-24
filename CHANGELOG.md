## Unreleased
- Added support for Minecraft 26.4 and 26.4.1 on Fabric and NeoForge
- Added optional rank label gradients with a `[rank_gradients]` table that maps an FTB Ranks ID, or the LuckPerms primary group when its prefix is used, to two hex colors. They show in the tab list, on linked servers, in overhead name tags and in NeoForge chat. Players in scoreboard teams the mod does not manage keep their overhead label.
- Added `<#RRGGBB>` as a standalone hex color, next to `&#RRGGBB` and the existing gradients.
- Added rotating footer tips with `footer_tips` and `tip_interval_seconds` (default 15). An empty list turns them off, and existing configs with a customized footer start with tips off.
- Added the optional Better Leveling placeholder `{xp}`.
- Added players from other servers on the same machine to the tab list, as subtle virtual entries such as `[Mons] PlayerName`. They are removed when the player leaves or that server goes offline. To turn it on, create `config/bettertablist.json`; the mod does not generate it, and sync stays off without it.
- Added `{network_online}` (local plus visible remote players) and `{remote_players}` (visible remote players only).
- `/tablist reload` now also reloads `config/bettertablist.json`.
- Fixed `{rank_prefix}` and the prefix shown on linked servers ignoring FTB Ranks. The text before `{name}` in the rank's `ftbranks.name_format` is used first, and the LuckPerms prefix only when that is blank.

## What's New in 1.8

- Added optional SimpleEconomy placeholders `{balance}` and `{balance_formatted}`.
- Added optional Better Leveling placeholders `{level}`, `{star}`, `{title}` and `{badge}`.
- Added `{display_name}` to `display_name_format`, which wraps the FTB Ranks `ftbranks.name_format` instead of being replaced by it.
- Both mods stay optional: without them, or with an incompatible version, their placeholders are empty. Values come from each mod's in-memory cache, so refreshing the tab list never touches their databases.

## What's New in 1.7

- Added support for Minecraft 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 on Fabric and NeoForge.
- Made generated configs easier to edit with section guides, setup examples, clear timing units, and one animation frame per line.
- Added missing config guidance while preserving custom values, comments, and legacy settings.
- Refreshed the setup documentation and Modrinth description for the 1.6 features.
- Fixed a `&#RRGGBB` code inside a gradient being shown as literal text.

## What's New in 1.6

- Added optional LuckPerms prefixes, suffixes, groups, and rank sorting.
- Added dimension, health, ping, and game-mode placeholders for player names.
- Added colored MSPT/CPU metrics and optional spark statistics, with improved update performance.
- Supports Fabric and NeoForge on Minecraft 1.21–1.21.11 and preserves existing name formats.
- Thanks to [MihailDenisov](https://github.com/MihailDenisov) for the original implementation and ideas!

## What's New in 1.5

- Added gradient color support with two syntax options:
  - MiniMessage-style: `<gradient:#FF0000:#0000FF>text</gradient>` (supports 2+ color stops)
  - TAB-style: `<#FF0000>text</#0000FF>` (2 colors)
- Gradients preserve formatting codes like `&l` (bold), `&o` (italic), etc.
- Improved color code parsing with proper Component-based text rendering
