# TownyConquest

A server-adapted reimplementation of SiegeWar (requires Towny 0.102+, Paper/Purpur, Java 21 or newer).
Installation: place `target/TownyConquest-1.0.0.jar` in `plugins/`. Configuration: `plugins/TownyConquest/config.yml`; messages: `messages.yml`. Reload: `/waradmin reload`.

## Compatibility
- **Minecraft:** 1.21–1.21.11 and 26.1–26.4.1 (tested on Paper 1.21.1, 1.21.11, 26.3, 26.4.1 and Purpur 26.3).
- **Java:** Java 21 for 1.21.x; Java 25 for 26.x servers.
- **Server cores:** Paper and Purpur. Spigot/Bukkit are not supported because Towny 0.102+ is Paper-only; Folia is not supported because the plugin uses the Bukkit scheduler.
- **Required:** Towny 0.102+ (tested with 0.102.0.10 and 0.103.3.0). Optional: Dynmap.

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
`/war declare|status|list|surrender|abandon|decide|release`, `/waradmin reload|list|start|end|skipprep|immunity|cooldown|discord|puppet|decisions|decide`.

## Mods (Create and others)
Block lists in the config accept `create:*`, `minecraft:tnt`, `*_door`, `'#minecraft:doors'`, `'@containers'`, etc.
(`protection.invaders.*-blacklist`, `break-whitelist`, `protection.explosions.immune-blocks`).
Blocks broken by Create contraptions acting as a fake player go through the same Towny events as regular players.
Explosions from TNT, Create and Create Aeronautics bombs break blocks only on active war territory; normal Towny protection outside the war is preserved.

## License

All rights reserved — source-available; see [LICENSE](LICENSE). The code is public for viewing only; reuse requires prior written permission. Releases published before this license change remain under MIT for those releases.
