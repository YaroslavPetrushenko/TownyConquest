package ru.townyconquest;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MsgAndSettingsTest {

    @Test
    void placeholdersAreNotExpandedRecursively(@TempDir Path dir) throws Exception {
        TestSupport.initMessages(dir, yaml -> {
            yaml.set("test.format", "a={a} b={b}");
            yaml.set("test.raw", "&a{a}");
        });

        assertEquals("a={b} b=X", Msg.get("test.format", "a", "{b}", "b", "X"));
        assertEquals(ChatColor.GREEN + "X", Msg.get("test.raw", "a", "X"));
        assertEquals("&aX", Msg.getRaw("test.raw", "a", "X"));
    }

    @Test
    void settingsClampInvalidValuesAndMatchDisabledWorlds() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("disabled-worlds", List.of("World_Nether"));
        yaml.set("war.preparation-minutes", -10);
        yaml.set("war.duration-minutes", 0);
        yaml.set("capture.chunk-seconds", -5);
        yaml.set("capture.home-multiplier", 0.2);
        yaml.set("resolution.puppet.min-payment", 10);
        yaml.set("resolution.puppet.max-payment", 5);
        Settings s = new Settings(yaml);

        assertTrue(s.isWorldDisabled("world_nether"));
        assertTrue(s.isWorldDisabled("WORLD_NETHER"));
        assertFalse(s.isWorldDisabled("world"));
        assertEquals(0, s.prepMillis);
        assertEquals(60_000L, s.durationMillis);
        assertEquals(1.0, s.chunkSeconds);
        assertEquals(1.0, s.homeMultiplier);
        assertEquals(10, s.puppetMin);
        assertEquals(10, s.puppetMax);
    }

    @Test
    void blockPatternsMatchNamespacesMasksAndGroups() {
        Settings.BlockPatterns patterns = new Settings.BlockPatterns(
                List.of("*_door", "minecraft:tnt", "@containers", "create:*"));

        assertTrue(patterns.matches(Material.OAK_DOOR));
        assertTrue(patterns.matches(Material.TNT));
        assertTrue(patterns.matches(Material.CHEST));
        assertFalse(patterns.matches(Material.STONE));
    }
}
