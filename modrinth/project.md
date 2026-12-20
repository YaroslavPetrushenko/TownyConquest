# TownyConquest: поля проекта на Modrinth

- Project type: Plugin
- Name / slug: TownyConquest / townyconquest
- Summary: Territory wars for Towny: chunk capture, puppet states and annexation.
- Categories: Game mechanics, Management
- Environment: Server
- Loaders: Paper, Spigot, Bukkit
- Game version: 1.21.1 (в plugin.yml `api-version: 1.20`)
- Version: 1.0.0 (Release), файл `TownyConquest-1.0.0.jar`, changelog `Initial release.`
- Icon: `icon.png`, Description: `description.md`

## Зависимости (проверены по коду и plugin.yml)

| Плагин | Тип на Modrinth | Откуда видно |
|---|---|---|
| Towny (0.102+) | **Required** | `depend: [Towny]`, десятки импортов `com.palmergames.bukkit.towny` |
| Dynmap | **Optional** | `softdepend: [dynmap]`; `DynmapHook` отключается, если Dynmap нет (ошибки перехватываются) |

Discord подключён через webhook-URL в конфиге, это не плагин. Экономика берётся у Towny (`TownyEconomyHandler`), поэтому отдельный Vault не нужен. Сборка против Towny 0.102.0.10 и dynmap-api 2.5.
