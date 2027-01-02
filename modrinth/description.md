# TownyConquest

Territory wars for [Towny](https://modrinth.com/plugin/towny): a SiegeWar-style alternative with **chunk capture, puppet states and annexation**. Needs Towny 0.102+, **Paper or Purpur**, Minecraft **1.21–1.21.11 / 26.1–26.4.1**, and Java 21 (1.21.x) or Java 25 (26.x).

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
- **Paper or Purpur** server core
- **Java 21** on 1.21.x, **Java 25** on 26.x
- Dynmap (optional)
- Spigot/Bukkit are not supported: Towny 0.102+ requires Paper. Folia is not supported because the plugin uses the Bukkit scheduler.

## Compatibility

- **Minecraft:** 1.21, 1.21.1–1.21.11, 26.1, 26.1.1, 26.1.2, 26.2, 26.3, 26.4, 26.4.1
- **Tested:** Paper 1.21.1, Paper 1.21.11, Paper 26.3, Paper 26.4.1, Purpur 26.3
- **Towny:** tested with 0.102.0.10 and 0.103.3.0

## Commands

- `/war` (`/conquest`, `/cq`): `declare`, `status`, `list`, `surrender`, `abandon`, `decide`, `release`
- `/waradmin` (`/wa`): `reload`, `list`, `start`, `end`, `skipprep`, `immunity`, `cooldown`, `puppet`, `decisions`, `decide`, `discord`

| Permission | Default |
|---|---|
| `townyconquest.admin` | op |
| `townyconquest.declare` | everyone (the rank rules in the config still apply) |
| `townyconquest.player` | everyone |

## Русское описание

Войны за территории для Towny: захват чанков обеими сторонами, марионетки и аннексия, подготовка и бой, иммунитеты, поддержка Create, Dynmap и Discord. Работает на Paper и Purpur с Minecraft 1.21–1.21.11 и 26.1–26.4.1 (Java 21 для 1.21.x, Java 25 для 26.x). Все настройки в `config.yml`, тексты в `messages.yml`.

## License

Source-available proprietary license (**All Rights Reserved**). You may download and use official unmodified builds on your server; copying, modifying, republishing or redistributing the source or builds requires prior written permission from the copyright holder. See the `LICENSE` file in the source repository for details.
