package ru.townyconquest;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import ru.townyconquest.command.WarAdminCommand;
import ru.townyconquest.command.WarCommand;
import ru.townyconquest.listeners.PlayerListener;
import ru.townyconquest.listeners.ProtectionListener;

public final class TownyConquest extends JavaPlugin {

    private Settings settings;
    private WarManager wars;
    private Discord discord;
    private DynmapHook dynmap;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Msg.load(this);
        settings = new Settings(getConfig());

        discord = new Discord(this);
        wars = new WarManager(this);
        wars.start();

        getServer().getPluginManager().registerEvents(new ProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);

        try {
            dynmap = new DynmapHook(this);
            dynmap.enable();
        } catch (Throwable t) {
            getLogger().warning("Не удалось подключить Dynmap: " + t);
        }

        bind("war", new WarCommand(this));
        bind("waradmin", new WarAdminCommand(this));
        getLogger().info("TownyConquest включён.");
    }

    @Override
    public void onDisable() {
        if (wars != null) wars.stop();
        if (discord != null) discord.shutdown();
        if (dynmap != null) dynmap.disable();
    }

    private void bind(String name, org.bukkit.command.TabExecutor exec) {
        PluginCommand c = getCommand(name);
        if (c != null) {
            c.setExecutor(exec);
            c.setTabCompleter(exec);
        }
    }

    public void reload() {
        reloadConfig();
        Msg.load(this);
        settings = new Settings(getConfig());
        wars.restartTask();
        try {
            if (dynmap != null) dynmap.enable();
        } catch (Throwable t) {
            getLogger().warning("Не удалось подключить Dynmap: " + t);
        }
    }

    public Settings settings() { return settings; }

    public WarManager wars() { return wars; }

    public Discord discord() { return discord; }
}
