# TownyConquest

Territory wars for [Towny](https://modrinth.com/plugin/towny): a SiegeWar-style alternative with **chunk capture, puppet states and annexation**. Needs Towny 0.102+, Paper / Spigot / Arclight 1.21+ and Java 21.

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

- **Towny 0.102+** (required)
- Dynmap (optional)
- Paper, Spigot or Arclight 1.21+, Java 21

## Commands

- `/war` (`/conquest`, `/cq`): `declare`, `status`, `list`, `surrender`, `abandon`, `decide`, `release`
- `/waradmin` (`/wa`): `reload`, `list`, `start`, `end`, `skipprep`, `immunity`, `puppet`, `decisions`, `decide`, `discord`

| Permission | Default |
|---|---|
| `townyconquest.admin` | op |
| `townyconquest.declare` | everyone (the rank rules in the config still apply) |
| `townyconquest.player` | everyone |

## Русское описание

Войны за территории для Towny: захват чанков обеими сторонами, марионетки и аннексия, подготовка и бой, иммунитеты, поддержка Create, Dynmap и Discord. Все настройки в `config.yml`, тексты в `messages.yml`.
