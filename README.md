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
- **Colors and gradients:** `&` codes, `&#RRGGBB` or `<#RRGGBB>` hex colors and gradients with two or more colors.
- **Rotating footer tips** on their own timer.
- **Player names** that can show dimension, health, ping, game mode and ranks.
- **AFK detection:** idle players turn grey and can get an `#AFK` label.
- **Sorting** by name or rank.
- **Live server stats:** TPS, MSPT, CPU, memory and uptime.
- **Network players:** list players from other servers on the same machine, off by default.
- **Reload in game**, no restart needed.

## Screenshots

![Tab list header with a player balance and level from SimpleEconomy and Better Leveling, and a footer with server stats](docs/screenshots/tablist-economy-level.png)

## Commands

| Command | What it does | Who |
|---|---|---|
| `/tablist reload` | Reload `config/tablist.toml` and `config/bettertablist.json` | Operators (level 2) |

## Optional Integrations

- **LuckPerms:** prefixes, suffixes, groups and sorting by rank when FTB Ranks has none.
- **FTB Ranks:** rank prefixes, rank names, name formats and sorting by rank.
- **spark:** rolling TPS and MSPT statistics.
- **[SimpleEconomy](https://modrinth.com/mod/simple-economies):** player balances.
- **[Better Leveling](https://github.com/sennecools/Better-Leveling):** level, XP, star, title and badge.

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

### Rank order

`sort_mode = "RANK"` lists players from highest to lowest rank: owner, admin, moderator, insanium, supremium,
imperium, tertium, prudentium, inferium, players with an equipped Wardrobe title (such as Mythic or Champion), badge or
name gradient, then everyone else. Players with the same rank are sorted by name, ignoring upper and lower case. IDs
ending in `_essence`, such as `insanium_essence`, count as the same rank.

FTB Ranks is used first. When a player has no FTB rank from this list, their LuckPerms groups are used, including inherited
ones. `name_formatting_provider` does not affect sorting, so this also works with `NONE`.

Players already in another mod's or your own scoreboard team stay in it, so they are not sorted by rank.

### Colors

| Syntax | Result |
|---|---|
| `&a`, `&l`, `&r` | Legacy color, format and reset codes |
| `&#FF5F6D` or `<#FF5F6D>` | Hex color for the text that follows |
| `<#FF5F6D>text</#FFC371>` | Two-color gradient |
| `<gradient:#FF5F6D:#FFC371:#4FACFE>text</gradient>` | Gradient with two or more colors |

### Footer tips

```toml
[appearance]
footer_tips = ["&7Use &f/rtp &7to explore", "&7Join our <#5865F2>Discord"]
tip_interval_seconds = 15
```

The footer shows one tip at a time and moves to the next every `tip_interval_seconds` (default 15).
An empty list (`footer_tips = []`) turns tips off. If you upgrade with a customized footer, tips start off and your footer stays as it is.

## Network Players

Servers on the same machine can show each other's players in the vanilla tab list, as subtle entries such as
`[Mons] PlayerName`. An entry disappears when that player leaves or their server goes offline. These entries are virtual:
the players are not connected to the local server.

To turn this on, create `config/bettertablist.json` yourself; the mod does not generate it. Sync is off when the file is missing or
`listenPort` is `0`.

Example for ATM10 and All The Mons, each listening on its own port and polling the other.

ATM10:

```json
{
  "peerSync": {
    "serverName": "All The Mods 10",
    "serverTag": "[ATM10]",
    "listenPort": 25610,
    "peers": ["http://127.0.0.1:25611/players"],
    "syncToken": "replace-with-a-long-random-secret",
    "pollIntervalSeconds": 5
  }
}
```

All The Mons:

```json
{
  "peerSync": {
    "serverName": "All The Mons",
    "serverTag": "[Mons]",
    "listenPort": 25611,
    "peers": ["http://127.0.0.1:25610/players"],
    "syncToken": "replace-with-a-long-random-secret",
    "pollIntervalSeconds": 5
  }
}
```

| Setting | Meaning |
|---|---|
| `serverName` | Full name of this server |
| `serverTag` | Short name shown in brackets before this server's players on other servers |
| `listenPort` | Port for this server's `/players` endpoint; `0` disables it |
| `peers` | Full URLs of the other servers, including `/players` |
| `syncToken` | Optional shared secret, the same on every server. Without it, any program on the machine can read the player list |
| `pollIntervalSeconds` | Seconds between polls (default 5) |

With `sort_mode = "RANK"`, local and remote players share one list in the same rank order. Servers on an older
version do not send ranks, so their players are listed with everyone else until you update that server.

`serverTag` only labels your players on other servers. To show a tag before the rank on this server too, add it to
`display_name_format` in `config/tablist.toml`:

```toml
[appearance]
name_formatting_provider = "FTB"
display_name_format = "&8[ATM10] &r{display_name} &7#AFK"
# With "LP": "&8[ATM10] &r{rank_prefix}&f{name} &7#AFK"
```

Run `/tablist reload` on each server after editing; this also restarts the listener. To test ATM10's endpoint from the same machine (leave out the header if you set no token):

```sh
curl -H "Authorization: Bearer replace-with-a-long-random-secret" http://127.0.0.1:25610/players
```

**Limitations**

- The endpoint listens on loopback only. Servers on different machines, or in containers with separate networks, cannot reach each other.
- Remote players refresh once per poll, so joins and leaves can show up to about `pollIntervalSeconds` late.
- When a poll fails, that server's players are removed until a later poll succeeds.
- Remote entries are display only.
- `syncToken` is stored as plain text, so keep the file private and never reuse a password.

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
| `{level}`, `{xp}`, `{star}`, `{title}`, `{badge}` | Better Leveling values |
| `{network_online}` | Local players plus visible remote players |
| `{remote_players}` | Visible remote players only |

SimpleEconomy and Better Leveling placeholders are empty when that mod is not installed.

**Names only** (`display_name_format`): `{name}`, `{rank}`, `{prefix}`, `{suffix}`, `{primary_group}`, `{dimension}`,
`{health}`, `{world}`, `{ping}`, `{gamemode}`, `{rank_prefix}` and `{display_name}` (your FTB Ranks name format).

`{prefix}`, `{suffix}` and `{primary_group}` need the `LP` provider. With `FTB`, a rank's `ftbranks.name_format`
replaces your format unless it contains `{display_name}`.

`{rank_prefix}` works with both `FTB` and `LP`: it is the text before `{name}` in the FTB Ranks name format. With `LP`,
the LuckPerms prefix is used when FTB Ranks has none. Linked servers show the same prefix.

### Rank gradients

To color rank labels with a two-color gradient, add entries under `[rank_gradients]` in `config/tablist.toml`. Without
entries, nothing changes.

```toml
[rank_gradients]
owner = ["#F6A6D8", "#8F7CFF"]
admin = ["#FF5A5F", "#FF9A52"]
moderator = ["#57C7FF", "#7B7CFF"]
inferium_essence = ["#54B77E", "#9BE0B5"]
prudentium_essence = ["#5EDB55", "#C7F55A"]
tertium_essence = ["#E0B53B", "#FFE06A"]
imperium_essence = ["#4A8CFF", "#7A5BFF"]
supremium_essence = ["#FF7A39", "#FF4E86"]
insanium_essence = ["#FF4F93", "#7E5CFF"]
```

- **Key:** the real FTB Ranks ID in lower case, not the label players see. When the label comes from the LuckPerms prefix
  instead, use the player's LuckPerms primary group.
- **Value:** the start and end color as `#RRGGBB`.
- **What is colored:** the existing rank label, including its brackets. The label text stays the same, and the player name
  stays white unless it is personalized. Ranks without an entry keep their current colors.
- **Where it shows:** the tab list, linked servers, overhead name tags and, on NeoForge, chat. It all runs on the server,
  so players install nothing.
- **Overhead name tags:** these use teams managed by Better TabList, even with `sort_mode = "NONE"`. Players already in
  another mod's or your own scoreboard team stay in it, so only their overhead label is left unchanged.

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
