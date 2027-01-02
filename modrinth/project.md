# TownyConquest: поля проекта на Modrinth

- Project type: Plugin
- Name / slug: TownyConquest / townyconquest
- Summary: Territory wars for Towny: symmetrical chunk capture, puppet states, annexation, Create/Aeronautics explosions, Dynmap and Discord.
- Categories: `game-mechanics`, `management`
- Environment: Server (`client_side: unsupported`, `server_side: required`)
- License: `LicenseRef-All-Rights-Reserved` (см. `LICENSE`)
- Loaders: `paper`, `purpur`
- Game versions: `1.21`, `1.21.1`–`1.21.11`, `26.1`, `26.1.1`, `26.1.2`, `26.2`, `26.3`, `26.4`, `26.4.1`
- Тестовые запуски: Paper 1.21.1 (Towny 0.102.0.10), Paper 1.21.11 (Towny 0.103.3.0), Paper 26.3 и 26.4.1 (Towny 0.103.3.0, Java 25), Purpur 26.3 (Towny 0.103.3.0, Java 25).
- Version: 1.0.0 (Release), файл `TownyConquest-1.0.0.jar`, changelog: `Первый релиз: захват чанков, подготовки и осады, марионетки и аннексия, взрывы Create/Aeronautics, Dynmap, Discord.`
- Icon: `icon.png`, Description: `description.md`
- `api-version`: `1.21` (принимается Paper/Purpur 1.21.x и 26.x)

Почему не Spigot/Bukkit/Folia:
- Towny 0.102+ (включая актуальный 0.103.3.0) публикуется только для Paper/Purpur/Folia; Spigot и Bukkit не поддерживаются требуемой версией Towny.
- Плагин использует обычный Bukkit-планировщик, поэтому Folia не заявляется.

## Зависимости (проверены по коду и plugin.yml)

| Плагин | Тип на Modrinth | Откуда видно |
|---|---|---|
| Towny (0.102+) | **Required** | `depend: [Towny]`, десятки импортов `com.palmergames.bukkit.towny` |
| Dynmap | **Optional** | `softdepend: [dynmap]`; `DynmapHook` отключается, если Dynmap нет (ошибки перехватываются) |

Discord подключён через webhook-URL в конфиге, это не плагин. Экономика берётся у Towny (`TownyEconomyHandler`), поэтому отдельный Vault не нужен. Сборка против Towny 0.102.0.10 и dynmap-api 2.5.
