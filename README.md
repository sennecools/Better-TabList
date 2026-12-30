<!-- github-only -->
<div align="center">

# Better TabList

**A configurable tab list for NeoForge and Fabric servers.**

[![CI](https://github.com/sennecools/Better-TabList/actions/workflows/ci.yml/badge.svg)](https://github.com/sennecools/Better-TabList/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/sennecools/Better-TabList?label=version&color=blue)](https://github.com/sennecools/Better-TabList/releases)
[![Modrinth downloads](https://img.shields.io/modrinth/dt/better-tablist?logo=modrinth&label=downloads&color=00AF5C)](https://modrinth.com/mod/better-tablist)

[![Minecraft 1.21 to 1.21.11, 26.1 to 26.1.2, 26.2 and 26.3](https://img.shields.io/badge/minecraft-1.21%E2%80%931.21.11%20%7C%2026.1%E2%80%9326.1.2%20%7C%2026.2%20%7C%2026.3-62B47A)](#compatibility)
[![Loaders: NeoForge and Fabric](https://img.shields.io/badge/loader-NeoForge%20%7C%20Fabric-F16436)](#compatibility)
[![Side: server only](https://img.shields.io/badge/side-server%20only-4FACFE)](#compatibility)
[![License: All Rights Reserved](https://img.shields.io/badge/license-All%20Rights%20Reserved-lightgrey)](#license)

</div>

<!-- /github-only -->
Better TabList replaces the vanilla tab list with animated headers and footers, gradients, rank prefixes, player status and live server stats.

Install it on the server only. Players join with a normal client and need nothing extra.

<!-- github-only -->
<img src="docs/images/hero.png" width="820" alt="Better TabList in game with a gradient header, player status names and a server status footer">

> [!NOTE]
> This page describes version 1.12.0 on `main`. The version badge shows the latest published release. If that is older, some
> features below are not in it yet: check the [changelog](CHANGELOG.md) or [build from source](#building).

<!-- /github-only -->
## Screenshots

| [Gradient showcase](docs/examples/gradient-showcase.toml) | [Ranks, balance and level](docs/examples/integrated-server.toml) |
|---|---|
| ![Gradient header, players with dimension and health, an AFK player in grey, and a footer with player count, ping and TPS](docs/screenshots/tablist-gradient.png) | ![Players sorted by rank with levels, a title and badges, and a footer with balance, level, title, rank and ping](docs/screenshots/tablist-economy-level.png) |
| **[Survival status](docs/examples/survival-status.toml)** | **[Performance dashboard](docs/examples/performance-dashboard.toml)** |
| ![Player list with dimension, health, ping and game mode for every player](docs/screenshots/tablist-survival.png) | ![Server monitor with TPS, MSPT, CPU, memory and uptime](docs/screenshots/tablist-performance.png) |

Each title links to the config behind the screenshot. Ranks, balance and level also need LuckPerms, SimpleEconomy and
Better Leveling. There is one more example: [animated minimal](docs/examples/animated-minimal.toml).

## Features

- **Animated header and footer** with as many frames as you like.
- **Colors and gradients:** `&` codes, `&#RRGGBB` or `<#RRGGBB>` hex colors and gradients with two or more colors.
- **Rotating footer tips** on their own timer.
- **Player names** that can show dimension, health, ping, game mode, ranks and
  [titles, badges, name gradients and nicknames](#titles-badges-and-nicknames).
- **AFK detection:** idle players turn grey and can get an `#AFK` label.
- **Sorting** by name, or by rank in [11 tiers](#rank-order) from owner to regular players.
- **Rank gradients** on rank labels in the tab list, overhead name tags and, on NeoForge, chat.
- **Live server stats:** TPS, MSPT, CPU, memory and uptime.
- **Network players:** list players from other servers on the same machine with their own skins. Rank sorting
  puts them in one list with local players. Off by default.
- **Reload in game**, no restart needed.

## Compatibility

| | |
|---|---|
| **Side** | Server only |
| **Minecraft** | 1.21 to 1.21.11, 26.1 to 26.1.2, 26.2 and 26.3 |
| **Loader** | NeoForge, or Fabric with [Fabric API](https://modrinth.com/mod/fabric-api) |
| **Java** | 21 for Minecraft 1.21.x, 25 for Minecraft 26.x |

These mods are optional. Better TabList works without them and uses them when they are installed:

- **LuckPerms:** prefixes, suffixes, groups and sorting by rank when FTB Ranks has none.
- **FTB Ranks:** rank prefixes, rank names, name formats and sorting by rank.
- **FTB Essentials:** nicknames.
- **spark:** rolling TPS and MSPT statistics.
- **[SimpleEconomy](https://modrinth.com/mod/simple-economies):** player balances.
- **[Better Leveling](https://github.com/sennecools/Better-Leveling):** level, XP, star, title, badge, name gradient and
  [name plate](#name-plates).

## Quick Start

1. Download the JAR for your exact Minecraft version and loader from [Modrinth](https://modrinth.com/mod/better-tablist/versions)
   and put it in the server's `mods/` folder. On Fabric, add [Fabric API](https://modrinth.com/mod/fabric-api) too.
2. Start the server once. This creates `config/tablist.toml`, with an explanation above every setting.
3. Edit that file, save it and run `/tablist reload` in game as an operator. No restart needed.

## Commands and Permissions

| Command | What it does | Who can use it |
|---|---|---|
| `/tablist reload` | Reloads `config/tablist.toml` and `config/bettertablist.json` | Operators (permission level 2 or higher) and the server console |

This is the only command, and the mod adds no permission nodes of its own. In the console, type it without the `/`.

## Configuration

This is a complete `config/tablist.toml` that works without any other mod. To use it, replace everything in the file,
change `server_name` and run `/tablist reload`. The mod adds its explanations back to the file.

```toml
[appearance]
server_name = "My Server"
header = ["#N<gradient:#FF5F6D:#FFC371>&l#SERVERNAME</gradient>#N"]
footer = ["#N&7Online &f#PLAYERCOUNT/#MAXPLAYERS  &7TPS #CTPS#N"]
footer_tips = ["&7Be kind to each other", "&7Press &fF3 &7to see your coordinates"]
tip_interval_seconds = 15
name_formatting_provider = "NONE"
display_name_format = "{name} &7#AFK"
show_cosmetics = true
update_interval = 500
animation_interval = 4

[sorting]
sort_mode = "ALPHABETICAL"

[rank_gradients]

[afk]
afk_enabled = true
afk_timeout = 300

[performance]
metrics_provider = "VANILLA"
```

| Setting | Meaning |
|---|---|
| `server_name` | Your server's name, shown wherever you write `#SERVERNAME` |
| `header`, `footer` | Text above and below the player list. Each quoted entry is one animation frame, and `#N` starts a new line within a frame. `[]` hides it |
| `footer_tips` | Tips shown one at a time below the footer. `[]` turns them off |
| `tip_interval_seconds` | Seconds before the next tip, 1 to 3600 |
| `name_formatting_provider` | Where ranks and prefixes come from: `"NONE"`, `"FTB"` (FTB Ranks) or `"LP"` (LuckPerms). New configs start with `"FTB"`, which is harmless without FTB Ranks |
| `display_name_format` | How each name looks in the list. See [Placeholders](#placeholders) |
| `show_cosmetics` | `true` (default) lets `{name}` also show Better Leveling cosmetics, and shows [name plates](#name-plates). See [Titles, badges and nicknames](#titles-badges-and-nicknames) |
| `update_interval` | Milliseconds between header and footer refreshes, 1 to 10000. `500` is twice per second. Names and sorting do not use this: names are checked every 5 server ticks and sorting every 10 |
| `animation_interval` | Refreshes before the next header or footer frame, 1 to 200. `4` with `update_interval = 500` is every 2 seconds |
| `sort_mode` | `"NONE"`, `"ALPHABETICAL"` or `"RANK"`. See [Rank order](#rank-order) |
| `[rank_gradients]` | Optional rank colors, empty by default. See [Rank gradients](#rank-gradients) |
| `afk_enabled` | `true` turns the names of idle players grey and fills in `#AFK` |
| `afk_timeout` | Seconds without walking, turning or chatting before a player is AFK, 10 to 3600 |
| `metrics_provider` | `"VANILLA"` for built-in server stats or `"SPARK"` for the spark mod |

The shorter TOML examples below show only the settings to change. Edit those lines in your file instead of pasting a second
`[appearance]` section, because each section may appear only once.

### Show LuckPerms ranks

With LuckPerms installed, change these settings. Players then show their LuckPerms prefix and suffix, sorted by rank.

```toml
[appearance]
name_formatting_provider = "LP"
display_name_format = "{prefix}{name}{suffix} &7#AFK"

[sorting]
sort_mode = "RANK"
```

### Titles, badges and nicknames

With Better Leveling installed, `{name}` in `display_name_format` shows the player's equipped badge and title before the name,
and colors the name with the equipped name gradient. This also works with your own format. The mod never rewrites it.

- **Turn it off:** set `show_cosmetics = false` under `[appearance]`. `{name}` then adds no title, badge or gradient, and no
  [name plate](#name-plates) is shown. Nicknames stay.
- **Choose the place yourself:** put `{title}` or `{badge}` in the format. Only the ones you place are then shown, so add both if
  you want both.
- In `config/betterleveling/config.json`, set `presentation.tabListNames` to `false` so only Better TabList formats the row.
  If both mods format it, Better Leveling can add a second, full title when the first is shortened in a crowded list.
- On NeoForge, keep `presentation.nameTags` set to `true` for the title and badge colors used in chat. Without a styled name
  tag, including on Fabric, titles use gold and badges use white. The equipped name gradient still works.
- **Nicknames:** with FTB Essentials installed, `{name}` shows the player's nickname. It is shown as plain text, so color codes
  and placeholders inside a nickname do nothing.
- **Long names:** when the list has several columns, titles added by `{name}` may be shortened or left out to keep the name and
  ping readable. An exceptionally long nickname is shortened last. Real player names are never shortened. The server cannot see
  a player's window size, so it aims for a screen 640 GUI pixels wide. On smaller screens or with more than 40 players,
  even the name, rank and hours alone can exceed the space in a vanilla column.

### Name plates

A name plate equipped in the Better Leveling Wardrobe also shows behind the player's name in the tab list.

- **What you need:** Better Leveling 1.4.0 or newer on a NeoForge server. Players see plates with
  Better UI 4.2.0 or newer on their client. Without it the list shows the same
  text as before.
- **Turn it off:** `show_cosmetics = false` also leaves out plates.
- **Linked servers:** see [Network Players](#network-players).

### Rank order

`sort_mode = "RANK"` sorts players into 11 tiers, highest first. Players in the same tier are sorted by name, ignoring upper
and lower case.

| Tier | Rank ID |
|---|---|
| 1 | `owner` |
| 2 | `admin` |
| 3 | `moderator` or `mod` |
| 4 | `insanium` or `insanium_essence` |
| 5 | `supremium` or `supremium_essence` |
| 6 | `imperium` or `imperium_essence` |
| 7 | `tertium` or `tertium_essence` |
| 8 | `prudentium` or `prudentium_essence` |
| 9 | `inferium` or `inferium_essence` |
| 10 | No rank above, but an equipped Better Leveling Wardrobe title, badge or name gradient |
| 11 | Everyone else |

This order is built in. Other rank IDs, such as `vip`, are listed with everyone else.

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
An empty list (`footer_tips = []`) turns tips off. A new config starts with sample tips for commands from other mods, such as
`/rtp` and `/bal`, so replace the ones your server does not have.
If you upgrade with a customized footer, tips start off and your footer stays as it is.

## Network Players

Servers on the same machine can show each other's players in the vanilla tab list, as subtle entries such as
`[Creative] PlayerName`, with the player's own skin. An entry disappears when that player leaves or their server goes
offline. These entries are virtual: the players are not connected to the local server.

To turn this on, create `config/bettertablist.json` yourself; the mod does not generate it. Sync is off when the file is missing or
`listenPort` is `0`.

This example links a survival and a creative server. Each listens on its own free port and asks the other for its players.
Replace the token with your own long random text, the same on both servers.

Survival server:

```json
{
  "peerSync": {
    "serverName": "Survival",
    "serverTag": "[Survival]",
    "listenPort": 25610,
    "peers": ["http://127.0.0.1:25611/players"],
    "syncToken": "replace-with-a-long-random-secret",
    "pollIntervalSeconds": 5
  }
}
```

Creative server:

```json
{
  "peerSync": {
    "serverName": "Creative",
    "serverTag": "[Creative]",
    "listenPort": 25611,
    "peers": ["http://127.0.0.1:25610/players"],
    "syncToken": "replace-with-a-long-random-secret",
    "pollIntervalSeconds": 5
  }
}
```

| Setting | Meaning |
|---|---|
| `peerSync` | Holds all the settings below |
| `serverName` | Full name of this server. Required when sync is on |
| `serverTag` | Short name shown in brackets before this server's players on other servers. Required when sync is on |
| `listenPort` | Free port for this server's `/players` endpoint, not your Minecraft port. `0` turns sync off |
| `peers` | Addresses of the other servers, as `http://127.0.0.1:<their listenPort>/players`. Only addresses on this machine are accepted |
| `syncToken` | Optional shared secret without spaces, the same on every server. Without it, any program on the machine can read the player list |
| `pollIntervalSeconds` | Seconds between polls of a server on 1.10.1 or older, or after an error, 1 to 3600 (default 5). Servers that both run 1.11.0 or newer pass on changes without waiting for it |

Players from a server on 1.11.0 or newer also show their title, badge, name gradient and nickname. Older servers do not send
or show these, so names stay plain there. You can update linked servers one at a time.

[Name plates](#name-plates) pass between servers that both run 1.12.0 or newer. A player from a server on an older version
has no plate, and older servers ignore the plates they receive.

With `sort_mode = "RANK"`, local and remote players share one list in the same rank order. Servers on an older
version do not send ranks, so their players are listed with everyone else until you update that server.

`serverTag` only labels your players on other servers. To show a tag before the rank on this server too, add it to
`display_name_format` in `config/tablist.toml`:

```toml
[appearance]
name_formatting_provider = "FTB"
display_name_format = "&8[Survival] &r{display_name} &7#AFK"
# With "LP": "&8[Survival] &r{rank_prefix}&f{name} &7#AFK"
```

Run `/tablist reload` on each server after editing; this also restarts the listener. To test the survival server's endpoint from the same machine (leave out the header if you set no token):

```sh
curl -H "Authorization: Bearer replace-with-a-long-random-secret" http://127.0.0.1:25610/players
```

**Limitations**

- The endpoint listens on loopback only. Servers on different machines, or in containers with separate networks, cannot reach each other.
- If either server runs 1.10.1 or older, remote players refresh once per poll. Joins and leaves can then show up to about
  `pollIntervalSeconds` late, and other changes up to about twice that.
- When a request fails, that server's players are removed until a later one succeeds.
- Remote entries are display only.
- Skins need the signed skin data that online-mode accounts have. Other players show a default skin.
- `syncToken` is stored as plain text, so keep the file private and never reuse a password.

## Placeholders

These work in the header, footer, tips and names:

| Placeholder | Shows |
|---|---|
| `#SERVERNAME`, `#PLAYERNAME` | Server name, player name |
| `#PLAYERCOUNT`, `#MAXPLAYERS` | Online players and slots |
| `#PING`, `#RANK`, `#AFK` | Ping, rank, AFK label |
| `#WORLD`, `#DIMENSION`, `#HEALTH` | Dimension name, dimension symbol, health |
| `#TPS`, `#MSPT`, `#CPU` | Server performance (`#CTPS`, `#CMSPT`, `#CCPU` are color-coded) |
| `#MEMORY`, `#UPTIME`, `#DATE`, `#TIME` | Memory, uptime, date and time |
| `#TPS_1M`, `#TPS_5M`, `#MSPT_P95` | spark statistics (`#C...` for color) |
| `{name}`, `{ping}`, `{gamemode}` | Player name, ping, game mode |
| `{world}`, `{dimension}`, `{health}` | Dimension name, dimension symbol, health |
| `{rank}`, `{rank_prefix}` | Rank and rank prefix from FTB Ranks or LuckPerms |
| `{prefix}`, `{suffix}`, `{primary_group}` | LuckPerms prefix, suffix and primary group |
| `{playtime}` | Whole hours played, such as `12h` |
| `{balance}`, `{balance_formatted}` | SimpleEconomy balance (raw or with currency) |
| `{level}`, `{xp}`, `{star}`, `{title}`, `{badge}` | Better Leveling values |
| `{network_online}` | Local players plus visible remote players |
| `{remote_players}` | Visible remote players only |

SimpleEconomy and Better Leveling placeholders are empty when that mod is not installed.

`{display_name}` works only in `display_name_format`. It is your FTB Ranks name format, or the plain name without one.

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

## FAQ

**Do players need to install anything?**
No. The mod runs on the server only.

**My changes do not show up.**
Run `/tablist reload` in game. If it fails, hover over the red error message to see the reason. Your previous settings stay
active until the file is valid. Fix mistakes before restarting, because the server cannot start with an invalid file.

**`{prefix}` is empty.**
Install LuckPerms, set `name_formatting_provider = "LP"` and check that the player's group has a prefix.

**`#TPS_1M`, `#TPS_5M` or `#MSPT_P95` shows `N/A`.**
These need the spark mod and `metrics_provider = "SPARK"`.

**The footer mentions commands my server does not have.**
Those are the sample tips. Edit `footer_tips`, or set it to `[]`.

**How do I go back to 1.10.1?**
Stop the server, replace the 1.11.0 JAR with the 1.10.1 JAR and start it again. Both config files can stay: 1.10.1 ignores
`show_cosmetics`. Linked servers can go back one at a time; they then use plain names and normal polling.
To hide only the cosmetics, set `show_cosmetics = false` and run `/tablist reload` instead.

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

The Fabric JARs include [Night Config](https://github.com/TheElectronWill/night-config), which has its own license, LGPL-3.0.

<!-- modrinth-end -->

## Building

You need Git and JDK 17 or newer. Gradle runs on Java 25 and compiles the 1.21.x targets with Java 21; it downloads
either one if it is missing.

```sh
git clone https://github.com/sennecools/Better-TabList.git
cd Better-TabList
./gradlew :1.21.1-neoforge:build --configure-on-demand
```

| Task | Command |
|---|---|
| Build and test one target | `./gradlew :<minecraft>-<loader>:build --configure-on-demand` |
| Build and test all 34 targets | `./gradlew build` |
| Start a real server and check the mod on it | `bash scripts/ci/server-smoke-test.sh <minecraft>-<loader>` |

The mod JAR is `versions/<target>/build/libs/tablist-<loader>-<minecraft>-<version>.jar`. The `-sources.jar` next to it is not
a mod. All targets are listed in [settings.gradle](settings.gradle).

[CI](https://github.com/sennecools/Better-TabList/actions/workflows/ci.yml) builds, tests and smoke tests every target on each
push to `main` and each pull request, and keeps the JARs for 14 days.

## License

All Rights Reserved, as declared by `mod_license` in [gradle.properties](gradle.properties) and in every JAR's mod metadata.
This repository has no separate `LICENSE` file, and being able to read the source does not make it open source.
Licenses of bundled libraries are in [THIRD_PARTY_LICENSES](THIRD_PARTY_LICENSES).
