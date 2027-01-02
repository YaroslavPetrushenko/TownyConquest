package ru.townyconquest;

import be.seeseemelk.mockbukkit.MockBukkit;
import com.palmergames.bukkit.towny.TownySettings;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

final class TestSupport {
    static final Logger LOG = Logger.getLogger("TownyConquestTest");

    static {
        if (Bukkit.getServer() == null) MockBukkit.mock();
        // Towny's Coord/Town/Nation classes read TownySettings during static initialization.
        TownySettings.loadDefaultConfig();
    }

    private TestSupport() { }

    static YamlConfiguration config() {
        try (InputStream in = TestSupport.class.getResourceAsStream("/config.yml");
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    static Settings settings() {
        return new Settings(config());
    }

    static Settings settings(Consumer<YamlConfiguration> customizer) {
        YamlConfiguration yaml = config();
        customizer.accept(yaml);
        return new Settings(yaml);
    }

    static void initMessages(Path dataDir) throws Exception {
        initMessages(dataDir, null);
    }

    static void initMessages(Path dataDir, Consumer<YamlConfiguration> customizer) throws Exception {
        Files.createDirectories(dataDir);
        YamlConfiguration yaml;
        try (InputStream in = TestSupport.class.getResourceAsStream("/messages.yml");
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            yaml = YamlConfiguration.loadConfiguration(reader);
        }
        if (customizer != null) customizer.accept(yaml);
        yaml.save(dataDir.resolve("messages.yml").toFile());

        TownyConquest plugin = mock(TownyConquest.class);
        when(plugin.getDataFolder()).thenReturn(dataDir.toFile());
        when(plugin.getResource("messages.yml")).thenAnswer(inv -> TestSupport.class.getResourceAsStream("/messages.yml"));
        Msg.load(plugin);
    }

    static TownyConquest plugin(Settings settings, Path dataDir) {
        TownyConquest plugin = mock(TownyConquest.class);
        when(plugin.settings()).thenReturn(settings);
        when(plugin.getLogger()).thenReturn(LOG);
        when(plugin.getDataFolder()).thenReturn(dataDir.toFile());
        when(plugin.discord()).thenReturn(mock(Discord.class));
        return plugin;
    }

    static WarManager manager(TownyConquest plugin) {
        return new WarManager(plugin);
    }

    @SuppressWarnings("unchecked")
    static <T> T invoke(Object target, String name, Class<?>[] parameterTypes, Object... args) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        return (T) method.invoke(target, args);
    }

    @SuppressWarnings("unchecked")
    static <T> T field(Object target, String name) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(target);
    }
}
