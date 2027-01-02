# TownyConquest

Territory wars for [Towny](https://modrinth.com/plugin/towny): a SiegeWar-style alternative with **chunk capture, puppet states and annexation**. Runs on **Paper/Purpur** with Towny 0.102+ on Minecraft **1.21–1.21.11 / 26.1–26.4.1**, and on legacy **CraftBukkit/Spigot** with Towny 0.101.2.0 on Minecraft **1.21–1.21.7**.

## How a war works

1. A mayor or king runs `/war declare <town>` (and `confirm`). No flags are needed.
2. **Preparation** phase, then the **battle** phase. Both lengths are configurable.
3. The war is symmetrical: **both sides** capture each other's chunks.
4. On **enemy** land you may only place and use blocks, not break them (only the owners can). On your own land normal Towny rules apply. Explosions break blocks and PvP between the sides is on.
5. A chunk is captured by standing in it while your side outnumbers the enemy. It must be next to an already captured chunk or the border.
6. The **town centre** (the chunk with `/t spawn`) takes longer to capture and has a grace period for recapture. Lose it and the town loses the war.
7. Territory changes hands **only after the war ends**:
   - centre held: every captured chunk goes to the town that took it;
   - centre lost: the winner chooses **puppet** (the loser pays a share of its treasury) or **annexation** (chunks transfer). If no choice is made in time, the default action applies.

## Features

- Declaration rules: ranks, confirmation, cost, minimum online players, distance, neutral towns, new-town protection
- Immunity for defenders and cooldown for attackers after a war
- Blocks and claim changes locked during a war
- Block lists with **mod support**: `create:*`, `#minecraft:doors`, `@containers` and more. Create contraptions go through the same Towny checks
- **Dynmap** integration: wars and captured chunks on the map (optional)
- **Discord webhook** announcement on declaration (optional)
- Every number is in `config.yml`, every text is in `messages.yml`, reload with `/waradmin reload`

## Requirements

- **Towny** (required): 0.102+ on Paper/Purpur, or 0.101.2.0 on CraftBukkit/Spigot.
- **Paper/Purpur:** Minecraft 1.21–1.21.11 and 26.1–26.4.1; Java 21 on 1.21.x, Java 25 on 26.x.
- **CraftBukkit/Spigot (legacy):** Towny 0.101.2.0, Minecraft 1.21–1.21.7, Java 21.
- **Dynmap** (optional).
- **Folia is not supported:** the plugin uses the standard Bukkit scheduler.
- Towny 0.102+ itself only loads on Paper/Purpur/Folia, so 1.21.8+ and 26.x require Paper or Purpur.

## Compatibility

| Core | Required Towny | Minecraft | Java |
|---|---|---|---|
| Paper, Purpur | 0.102+ (tested 0.102.0.10, 0.103.3.0) | 1.21–1.21.11, 26.1–26.4.1 | 21 on 1.21.x, 25 on 26.x |
| CraftBukkit, Spigot (legacy) | 0.101.2.0 | 1.21–1.21.7 | 21 |

- **Minecraft versions listed on Modrinth:** 1.21, 1.21.1–1.21.11, 26.1, 26.1.1, 26.1.2, 26.2, 26.3, 26.4, 26.4.1.
- **Tested:** Paper 1.21.1, Paper 1.21.11, Paper 26.3, Paper 26.4.1, Purpur 26.3, CraftBukkit 1.21.1 (Towny 0.101.2.0), Spigot 1.21.1 (Towny 0.101.2.0).

## Commands

Aliases: `/war` = `/conquest` = `/cq`; `/waradmin` = `/wa`. Arguments in `<angle brackets>` are required, `[square brackets]` are optional.

### Player commands — `/war`

| Command | Who | Description |
|---|---|---|
| `/war declare <town> [confirm]` | Mayor, king or allowed town/nation rank | Declares war. If `declare.require-confirm` is true, the first call shows preparation and battle durations and asks for `/war declare <town> confirm`. |
| `/war status [town]` | Everyone | Shows phase and remaining time, captured chunks, home-centre state, immunity, cooldown and puppet relations for your town or the named town. |
| `/war list` | Everyone | Lists active wars with phase and captured/total chunks. |
| `/war surrender` | Defender's leader | Surrenders; the attacker gets the winner decision when `resolution.surrender.counts-as-home-capture` is enabled. |
| `/war abandon` | Attacker's leader | Ends the war. Captured chunks stay with their captors when `resolution.abandon.keep-captured-chunks` and `no-home-capture.transfer-captured-chunks` are enabled. |
| `/war decide <puppet\|annex> [town]` | Top-ranked online player of the winning side | Chooses the defeated town's fate. `town` is the defeated town and may be omitted when only one decision is available. |
| `/war release <town>` | Overlord's leader | Frees a puppet town. |

Examples:

```text
/war declare BravoTown
/war declare BravoTown confirm
/war status BravoTown
/war decide puppet BravoTown
/war decide annex BravoTown
/war release BravoTown
```

### Admin commands — `/waradmin` (permission `townyconquest.admin`)

| Command | Description |
|---|---|
| `/waradmin reload` | Reloads `config.yml` and `messages.yml`, restarts the war task and refreshes Dynmap. |
| `/waradmin list` | Lists all wars in preparation and active battle. |
| `/waradmin start <attacker> <defender> [now]` | Starts a war and bypasses declaration checks. Add `now` to skip preparation. Example: `/wa start AlphaTown BravoTown now`. |
| `/waradmin end <town> [cancel\|finish]` | Ends the named town's war. Default `cancel` is silent and does not resolve territory; `finish` resolves it as a time expiry. |
| `/waradmin skipprep <town>` | Moves the war into active battle immediately and resets the battle timer to full duration. |
| `/waradmin immunity <town> <hours\|clear>` | Sets or clears immunity from declarations. |
| `/waradmin cooldown <town> <hours\|clear>` | Sets or clears the attacker declaration cooldown. |
| `/waradmin puppet set <vassal> <overlord>` | Creates a puppet relation; self and cyclic relations are rejected. |
| `/waradmin puppet remove <vassal>` | Removes the puppet relation. |
| `/waradmin decisions` | Shows pending winner decisions and all puppet relations. |
| `/waradmin decide <winner-town> <puppet\|annex>` | Applies the winner's decision immediately. |
| `/waradmin discord` | Sends a test message to the configured Discord webhook. |

### Permissions

| Permission | Default |
|---|---|
| `townyconquest.admin` | op |
| `townyconquest.declare` | everyone (the rank rules in the config still apply) |
| `townyconquest.player` | everyone |

### Configuration overview

- `declare.*` — who may declare, confirmation, cost, online player minimums, distance, same-world, neutral towns, new-town protection.
- `war.*` — preparation/battle duration, nation participation, early end when all chunks are captured, claim/delete locks.
- `capture.*` — capture/recapture timers, home multiplier and grace, advantage mode, speed bonus, decay/freeze, path and diagonal rules, counted game modes.
- `protection.*` — invader place/use/break rules, own-placed block breaking, block blacklists/whitelists, explosions, entity damage, PvP, fire.
- `resolution.*` — no-home-capture transfers, abandon/surrender behavior, decision timeout/ranking, annex and puppet settings.
- `immunity.*`, `bossbar.*`, `broadcast.*`, `discord.*`, `dynmap.*`, `disabled-worlds`, `autosave-minutes`.

## Русское описание

Войны за территории для Towny: захват чанков обеими сторонами, марионетки и аннексия, подготовка и бой, иммунитеты, поддержка Create, Dynmap и Discord. Работает на Paper/Purpur с Towny 0.102+ (Minecraft 1.21–1.21.11 и 26.1–26.4.1; Java 21 для 1.21.x, Java 25 для 26.x) и на CraftBukkit/Spigot с Towny 0.101.2.0 (Minecraft 1.21–1.21.7, Java 21). Все настройки в `config.yml`, тексты в `messages.yml`.

## License

Source-available proprietary license (**All Rights Reserved**). You may download and use official unmodified builds on your server; copying, modifying, republishing or redistributing the source or builds requires prior written permission from the copyright holder. See the `LICENSE` file in the source repository for details.
