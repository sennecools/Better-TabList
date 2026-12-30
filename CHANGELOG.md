## What's New in 1.12.0

- Better Leveling name plates now show in the tab list, for local players and players from linked servers. Players see them with Better UI 4.2.0 or newer. Without it, the tab list looks the same as in 1.11.1.
- Plates need Better Leveling 1.4.0 or newer and, like its name plates, NeoForge.
- `show_cosmetics = false` also leaves out plates.
- Linked servers pass a plate on when both run 1.12.0. A server on an older version keeps working, and its players have no plate. Servers on older versions ignore the plates you send.
- No config changes. To go back to 1.11.1, put the old JAR back.

## What's New in 1.11.1

- The tab list uses less server time. Text that did not change is no longer colored again on every refresh, and only the metrics your header, footer or names show are formatted. The text looks the same as in 1.11.0.
- The built-in CPU value is only read when a text shows `#CPU` or `#CCPU`. If only some animation frames show it, it covers the time since it was last shown.
- No config changes. To go back to 1.11.0, put the old JAR back.

## What's New in 1.11.0

- `{name}` in `display_name_format` now also shows the player's equipped Better Leveling badge and title, and colors the name with the equipped name gradient. Existing custom formats get this without a change and are never rewritten. If your format contains `{title}` or `{badge}`, only the ones you placed are shown.
- Added `show_cosmetics` (default `true`). Set it to `false` to leave out these added titles, badges and gradients. Nicknames stay.
- Set `presentation.tabListNames` to `false` in `config/betterleveling/config.json` to avoid duplicate titles on crowded lists.
- `{name}` now shows the player's FTB Essentials nickname, as plain text. FTB Essentials stays optional.
- In a list with several columns, added titles may be shortened or left out to keep names and ping readable. Exceptionally long nicknames are shortened last, and real player names never. The server aims for a screen 640 GUI pixels wide, because it cannot see a player's window size.
- `update_interval` now only sets the pace of the header and footer. Names are checked every 5 server ticks and sorting every 10. A name is only sent again when something in it changed.
- Players from linked servers now show their title, badge, name gradient and nickname too.
- Linked servers that both run 1.11.0 now pass on changes without waiting for the next poll. `pollIntervalSeconds` still applies with older servers and after errors.
- To go back to 1.10.1, put the old JAR back. The config files can stay as they are.

## What's New in 1.9 and 1.10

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
