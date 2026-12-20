<!-- github-only -->
<div align="center">

# Better TabList

**A configurable tab list for NeoForge and Fabric servers.**

[![Modrinth downloads](https://img.shields.io/modrinth/dt/better-tablist?logo=modrinth&label=downloads&color=00AF5C)](https://modrinth.com/mod/better-tablist)
[![Minecraft versions](https://img.shields.io/badge/minecraft-1.21%20--%2026.3-62B47A)](https://modrinth.com/mod/better-tablist/versions)
[![Latest version](https://img.shields.io/modrinth/v/better-tablist?label=latest&color=4FACFE)](https://modrinth.com/mod/better-tablist/changelog)
[![Loaders](https://img.shields.io/badge/loader-NeoForge%20%7C%20Fabric-F16436)](https://modrinth.com/mod/better-tablist/versions)
[![License](https://img.shields.io/badge/license-All%20Rights%20Reserved-lightgrey)](#license)
[![Build](https://github.com/sennecools/Better-TabList/actions/workflows/build.yml/badge.svg)](https://github.com/sennecools/Better-TabList/actions/workflows/build.yml)

</div>

<!-- /github-only -->
Better TabList replaces the vanilla tab list with animated headers and footers, gradients, rank prefixes, player status and live server stats.

**Minecraft 1.21 to 1.21.11 and 26.1 to 26.3** · **NeoForge and Fabric** · **Java 21 or 25** · Server-side, no client install needed

<!-- github-only -->
<img src="docs/images/hero.png" width="820" alt="Better TabList in game with a gradient header, player status names and a server status footer">

<!-- /github-only -->
## Features

- **Animated header and footer** with as many frames as you like.
- **Colors and gradients:** `&` codes, `&#RRGGBB` hex colors and gradient text.
- **Player names** that can show dimension, health, ping, game mode and ranks.
- **AFK detection:** idle players turn grey and can get an `#AFK` label.
- **Sorting** by name or rank.
- **Live server stats:** TPS, MSPT, CPU, memory and uptime.
- **Reload in game**, no restart needed.

## Screenshots

![Tab list header with a player balance and level from SimpleEconomy and Better Leveling, and a footer with server stats](docs/screenshots/tablist-economy-level.png)

## Commands

| Command | What it does | Who |
|---|---|---|
| `/tablist reload` | Reload `config/tablist.toml` | Operators (level 2) |

## Optional Integrations

- **LuckPerms:** prefixes, suffixes, groups and sorting by group weight.
- **FTB Ranks:** rank names, name formats and sorting by rank power.
- **spark:** rolling TPS and MSPT statistics.
- **[SimpleEconomy](https://modrinth.com/mod/simple-economies):** player balances.
- **[Better Leveling](https://github.com/sennecools/Better-Leveling):** level, star, title and badge.

## Installation

1. Download the JAR for your exact Minecraft version and loader from [Modrinth](https://modrinth.com/mod/better-tablist/versions) and put it in `mods/`.
2. Fabric also needs [Fabric API](https://modrinth.com/mod/fabric-api). Use Java 21 for 1.21.x and Java 25 for 26.x.
3. Start the server once to create `config/tablist.toml`. The file explains every setting.
4. Edit it, then run `/tablist reload`.

Each entry in `header` or `footer` is one animation frame. Use `#N` for a new line within a frame.

```toml
[appearance]
server_name = "My Server"
header = ["#N<gradient:#FF5F6D:#FFC371>&l#SERVERNAME</gradient>#N"]
footer = ["#N&7Online &f#PLAYERCOUNT/#MAXPLAYERS  &7TPS #CTPS#N"]
name_formatting_provider = "LP" # NONE, FTB or LP
display_name_format = "{prefix}{name}{suffix} &7#AFK"

[sorting]
sort_mode = "RANK" # NONE, ALPHABETICAL or RANK
```

Ready-made examples: [gradient showcase](https://github.com/sennecools/Better-TabList/blob/main/docs/examples/gradient-showcase.toml),
[performance dashboard](https://github.com/sennecools/Better-TabList/blob/main/docs/examples/performance-dashboard.toml),
[survival status](https://github.com/sennecools/Better-TabList/blob/main/docs/examples/survival-status.toml),
[animated minimal](https://github.com/sennecools/Better-TabList/blob/main/docs/examples/animated-minimal.toml) and
[integrated server](https://github.com/sennecools/Better-TabList/blob/main/docs/examples/integrated-server.toml).

## Placeholders

**Header, footer and names**

| Placeholder | Shows |
|---|---|
| `#SERVERNAME`, `#PLAYERNAME` | Server name, player name |
| `#PLAYERCOUNT`, `#MAXPLAYERS` | Online players and slots |
| `#PING`, `#RANK`, `#AFK` | Ping, rank, AFK label |
| `#WORLD`, `#DIMENSION`, `#HEALTH` | Dimension name, dimension symbol, health |
| `#TPS`, `#MSPT`, `#CPU` | Server performance (`#CTPS`, `#CMSPT`, `#CCPU` are color-coded) |
| `#MEMORY`, `#UPTIME`, `#DATE`, `#TIME` | Memory, uptime, date and time |
| `#TPS_1M`, `#TPS_5M`, `#MSPT_P95` | spark statistics (`#C...` for color) |
| `{balance}`, `{balance_formatted}` | SimpleEconomy balance (raw or with currency) |
| `{level}`, `{star}`, `{title}`, `{badge}` | Better Leveling values |

**Names only** (`display_name_format`): `{name}`, `{rank}`, `{prefix}`, `{suffix}`, `{primary_group}`, `{dimension}`,
`{health}`, `{world}`, `{ping}`, `{gamemode}` and `{display_name}` (your FTB Ranks name format).

`{prefix}`, `{suffix}` and `{primary_group}` need the `LP` provider. With `FTB`, a rank's `ftbranks.name_format`
replaces your format unless it contains `{display_name}`.

## Support

Bug reports and ideas go to the [issue tracker](https://github.com/sennecools/Better-TabList/issues). Please include your
Minecraft version, loader and `latest.log`.

## Related Mods

Part of a small set of server-side mods that work alone and pick each other up when installed together:
[SimpleEconomy](https://modrinth.com/mod/simple-economies) for money and shops,
[Better Leveling](https://github.com/sennecools/Better-Leveling) for levels and daily challenges,
[Better-RTP](https://github.com/sennecools/Better-RTP) for random teleports and
[Better Discord Link](https://github.com/sennecools/Better-Discord-Link) for the Discord bridge.

## Credits

Made by **sennecools** and **NeofastFTL**. LuckPerms support, dimension and health display and performance metric work
is based on code by [MihailDenisov](https://github.com/MihailDenisov/Better-TabList/tree/LPintegration).
Inspired by [Tab List](https://modrinth.com/mod/tab-list).

<!-- modrinth-end -->

## Building

Run `./gradlew build` (Java 25), or a single target such as `./gradlew :1.21.1-neoforge:build --configure-on-demand`.
JARs end up in `versions/<target>/build/libs/`.

## License

All Rights Reserved.
