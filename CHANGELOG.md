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
