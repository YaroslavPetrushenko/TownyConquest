# TownyConquest: поля проекта на Modrinth

- Project type: Plugin
- Name / slug: TownyConquest / townyconquest
- Summary: Territory wars for Towny: symmetrical chunk capture, puppet states, annexation, Create/Aeronautics explosions, Dynmap and Discord.
- Categories: `game-mechanics`, `management`
- Environment: Server (`client_side: unsupported`, `server_side: required`)
- License: `LicenseRef-All-Rights-Reserved` (см. `LICENSE`)
- Loaders: `paper`, `purpur`, `bukkit`, `spigot`
- Game versions: `1.21`, `1.21.1`–`1.21.11`, `26.1`, `26.1.1`, `26.1.2`, `26.2`, `26.3`, `26.4`, `26.4.1`
- Тестовые запуски: Paper 1.21.1 (Towny 0.102.0.10), Paper 1.21.11 (Towny 0.103.3.0), Paper 26.3 и 26.4.1 (Towny 0.103.3.0, Java 25), Purpur 26.3 (Towny 0.103.3.0, Java 25), CraftBukkit 1.21.1 и Spigot 1.21.1 (Towny 0.101.2.0, Java 21).
- Version: 1.0.1 (Release, Paper/Purpur, MC 1.21–1.21.11 / 26.1–26.4.1) и 1.0.1-bukkit (Release, CraftBukkit/Spigot, MC 1.21–1.21.7); файл `TownyConquest-1.0.1.jar`.
- 1.0.1 changelog: `Добавлен безопасный текстовый fallback выбора судьбы города для CraftBukkit и поддержка Towny 0.101.2.0 на CraftBukkit/Spigot (Minecraft 1.21–1.21.7); команды и совместимость подробно описаны в README.`
- Icon: `icon.png`, Description: `description.md`
- `api-version`: `1.21` (принимается Paper/Purpur 1.21.x и 26.x, а также CraftBukkit/Spigot 1.21.x)

Матрица ядер:
- Paper/Purpur + Towny 0.102+ (тест 0.103.3.0): Minecraft 1.21–1.21.11 и 26.1–26.4.1; Java 21 на 1.21.x, Java 25 на 26.x.
- CraftBukkit/Spigot + Towny 0.101.2.0: Minecraft 1.21–1.21.7, Java 21. Актуальный Towny 0.102+ на CraftBukkit/Spigot не загружается (нужен Paper), поэтому на 1.21.8+ и 26.x для Bukkit/Spigot версий Towny нет.
- Folia не поддерживается: плагин использует обычный Bukkit-планировщик.

## Зависимости (проверены по коду и plugin.yml)

| Плагин | Тип на Modrinth | Откуда видно |
|---|---|---|
| Towny (0.102+ на Paper/Purpur; 0.101.2.0 на CraftBukkit/Spigot) | **Required** | `depend: [Towny]`, десятки импортов `com.palmergames.bukkit.towny` |
| Dynmap | **Optional** | `softdepend: [dynmap]`; `DynmapHook` отключается, если Dynmap нет (ошибки перехватываются) |

Discord подключён через webhook-URL в конфиге, это не плагин. Экономика берётся у Towny (`TownyEconomyHandler`), поэтому отдельный Vault не нужен. Сборка против Towny 0.102.0.10 и dynmap-api 2.5.
