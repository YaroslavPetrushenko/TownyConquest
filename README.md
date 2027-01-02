# TownyConquest

A server-adapted reimplementation of SiegeWar for Towny: symmetrical chunk capture, siege preparation, puppet states, annexation, Create/Aeronautics explosions, Dynmap and Discord integration.

Installation: place `target/TownyConquest-1.0.1.jar` in `plugins/`. Configuration: `plugins/TownyConquest/config.yml`; messages: `plugins/TownyConquest/messages.yml`. Reload: `/waradmin reload`.

## Compatibility

| Server core | Required Towny | Minecraft | Java |
|---|---|---|---|
| Paper, Purpur | 0.102+ (tested 0.102.0.10, 0.103.3.0) | 1.21–1.21.11, 26.1–26.4.1 | 21 on 1.21.x, 25 on 26.x |
| CraftBukkit, Spigot (legacy) | 0.101.2.0 | 1.21–1.21.7 | 21 |

- **Tested:** Paper 1.21.1, 1.21.11, 26.3, 26.4.1; Purpur 26.3; CraftBukkit 1.21.1 and Spigot 1.21.1 with Towny 0.101.2.0.
- **Why the split:** Towny 0.102+ only ships for Paper/Purpur/Folia and does not load on CraftBukkit/Spigot. On CraftBukkit/Spigot use the last Bukkit-compatible Towny 0.101.2.0 (Minecraft 1.21–1.21.7).
- **Folia is not supported:** the plugin uses the standard Bukkit scheduler.
- **Optional:** Dynmap.

## How a war unfolds
1. `/war declare <town>` (+ `confirm`) — the mayor/king declares war. There are no flags.
2. A preparation phase (`war.preparation-minutes`), then combat (`war.duration-minutes`).
3. A symmetric war: **both sides** capture each other's chunks (attackers capture the defender's chunks; defenders capture the attacking town's chunks).
4. On **foreign territory**, you may only **place and use** blocks; you cannot break them (only the territory's owners can break blocks).
   On **your own territory** (including attackers on their own land), breaking blocks follows the usual Towny rules. Explosions can break blocks. PvP between the warring sides is enabled.
5. Capturing a chunk: you must stand in it while your side has more players there than the enemy (or no enemies are present). The required time is `capture.chunk-seconds`.
   A chunk is capturable only if it is adjacent to an already captured chunk or to the territory border (a "path").
6. **The town center is the chunk containing the spawn (`/t spawn`).** It takes `capture.home-multiplier` times longer to capture and can only be reached through a captured neighboring chunk.
   After the center is captured, its owner has `capture.home-grace-minutes` (5 minutes) to retake it. If they fail, the war ends and the town loses.
7. Territories change hands **only after the war ends**:
   - The center was not lost (time ran out, the attacker left) — each captured chunk goes to the town that captured it;
   - The center was lost — the winner (the nation king, or otherwise the mayor) chooses **puppet** (the loser pays a percentage of its treasury)
     or **annexation** (territories transfer to the winner). Use `/war decide puppet|annex` or the buttons in chat.
     If no choice is made within `resolution.decision.timeout-hours`, `default-action` is applied.

## Commands

Aliases: `/war` = `/conquest` = `/cq`; `/waradmin` = `/wa`. Arguments in `<angle brackets>` are required, `[square brackets]` are optional.

### Player commands — `/war`

| Command | Who | Description |
|---|---|---|
| `/war declare <town> [confirm]` | Mayor, king or allowed town/nation rank | Declares war. With `declare.require-confirm: true`, the first call shows preparation/battle duration and asks for `/war declare <town> confirm`. |
| `/war status [town]` | Everyone | Shows phase and remaining time, captured chunks, home-centre state, immunity, cooldown and puppet relations for your town or the named town. |
| `/war list` | Everyone | Lists active wars with phase and captured/total chunks. |
| `/war surrender` | Defender's leader | Surrenders; the attacker gets the winner decision (puppet/annex) when `resolution.surrender.counts-as-home-capture` is enabled. |
| `/war abandon` | Attacker's leader | Ends the war. Captured chunks remain with their captors when `resolution.abandon.keep-captured-chunks` and `no-home-capture.transfer-captured-chunks` are enabled. |
| `/war decide <puppet\|annex> [town]` | Top-ranked online player of the winning side | Chooses the defeated town's fate. `town` is the defeated town; optional if only one pending decision fits. |
| `/war release <town>` | Overlord's leader | Frees a puppet town. |

Examples:

```text
/war declare BravoTown
/war declare BravoTown confirm
/war status
/war status BravoTown
/war decide puppet BravoTown
/war decide annex BravoTown
/war release BravoTown
```

### Admin commands — `/waradmin` (permission `townyconquest.admin`)

| Command | Description |
|---|---|
| `/waradmin reload` | Reloads `config.yml` and `messages.yml`, restarts the war task and refreshes Dynmap. |
| `/waradmin list` | Lists all wars (preparation and active). |
| `/waradmin start <attacker> <defender> [now]` | Starts a war, bypassing declaration checks. Add `now` to skip preparation. Example: `/wa start AlphaTown BravoTown now`. |
| `/waradmin end <town> [cancel\|finish]` | Ends the war of the named town. Default `cancel` ends silently without resolving territory; `finish` resolves it as a time expiry. |
| `/waradmin skipprep <town>` | Moves the named town's war from preparation to active battle and resets the battle timer to full duration. |
| `/waradmin immunity <town> <hours\|clear>` | Sets or clears a town's immunity from declarations. Negative values expire immediately. |
| `/waradmin cooldown <town> <hours\|clear>` | Sets or clears a town's attacker cooldown. |
| `/waradmin puppet set <vassal> <overlord>` | Makes one town a puppet of another (rejects self/cyclic relations). |
| `/waradmin puppet remove <vassal>` | Removes the puppet relation. |
| `/waradmin decisions` | Shows pending winner decisions and all puppet relations. |
| `/waradmin decide <winner-town> <puppet\|annex>` | Applies the winner's decision immediately. |
| `/waradmin discord` | Sends a test message to the configured Discord webhook. |

### Permissions

| Permission | Default | Purpose |
|---|---|---|
| `townyconquest.admin` | op | All `/waradmin` subcommands. |
| `townyconquest.declare` | everyone | `/war declare`; rank rules from `declare.allow-mayor`, `declare.allow-king`, `declare.allowed-town-ranks`, `declare.allowed-nation-ranks` also apply. |
| `townyconquest.player` | everyone | Declared base `/war` permission. |

### Configuration overview

- `declare.*` — who may declare, confirmation, cost, online player minimums, distance, same-world, neutral towns, new-town protection.
- `war.*` — preparation/battle duration, nation participation, early end when all chunks are captured, claim/delete locks.
- `capture.*` — capture/recapture timers, home multiplier and grace, advantage mode, speed bonus, decay/freeze, path and diagonal rules, counted game modes.
- `protection.*` — invader place/use/break rules, own-placed block breaking, block blacklists/whitelists, explosions, entity damage, PvP, fire.
- `resolution.*` — no-home-capture transfers, abandon/surrender behavior, decision timeout/ranking, annex and puppet settings.
- `immunity.*`, `bossbar.*`, `broadcast.*`, `discord.*`, `dynmap.*`, `disabled-worlds`, `autosave-minutes`.

## Mods (Create and others)
Block lists in the config accept `create:*`, `minecraft:tnt`, `*_door`, `'#minecraft:doors'`, `'@containers'`, etc.
(`protection.invaders.*-blacklist`, `break-whitelist`, `protection.explosions.immune-blocks`).
Blocks broken by Create contraptions acting as a fake player go through the same Towny events as regular players.
Explosions from TNT, Create and Create Aeronautics bombs break blocks only on active war territory; normal Towny protection outside the war is preserved.

## License

All rights reserved — source-available; see [LICENSE](LICENSE). The code is public for viewing only; reuse requires prior written permission. Releases published before this license change remain under MIT for those releases.
