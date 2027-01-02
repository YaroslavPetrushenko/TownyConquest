package ru.townyconquest;

import com.palmergames.bukkit.towny.event.actions.TownyBuildEvent;
import com.palmergames.bukkit.towny.event.actions.TownyDestroyEvent;
import com.palmergames.bukkit.towny.event.actions.TownyExplodingBlocksEvent;
import com.palmergames.bukkit.towny.event.actions.TownySwitchEvent;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.WorldCoord;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import ru.townyconquest.command.WarAdminCommand;
import ru.townyconquest.command.WarCommand;
import ru.townyconquest.listeners.ProtectionListener;
import ru.townyconquest.model.Side;
import ru.townyconquest.model.War;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.contains;

class CommandsAndProtectionTest {

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() throws Exception {
        TestSupport.initMessages(dir);
    }

    @Test
    void tabCompletionHandlesEmptyArguments() {
        Settings s = TestSupport.settings();
        TownyConquest plugin = mock(TownyConquest.class);
        when(plugin.settings()).thenReturn(s);
        when(plugin.wars()).thenReturn(mock(WarManager.class));
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission(anyString())).thenReturn(true);

        List<String> war = new WarCommand(plugin).onTabComplete(sender, null, "war", new String[0]);
        List<String> admin = new WarAdminCommand(plugin).onTabComplete(sender, null, "waradmin", new String[0]);

        assertTrue(war.contains("declare"));
        assertTrue(admin.contains("reload"));
        assertFalse(admin.isEmpty());
    }

    @Test
    void adminCommandAnswersWithClearPermissionMessage() {
        Settings s = TestSupport.settings();
        TownyConquest plugin = mock(TownyConquest.class);
        when(plugin.settings()).thenReturn(s);
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("townyconquest.admin")).thenReturn(false);

        boolean handled = new WarAdminCommand(plugin).onCommand(sender, null, "waradmin", new String[]{"list"});

        assertTrue(handled);
        verify(sender).sendMessage(contains("нет прав"));
    }

    @Test
    void canPlaceFalseDeniesForeignBuildEvenIfTownyAllowsIt() {
        Settings s = TestSupport.settings(y -> y.set("protection.invaders.can-place", false));
        TownyConquest plugin = mock(TownyConquest.class);
        WarManager wm = mock(WarManager.class);
        when(plugin.settings()).thenReturn(s);
        when(plugin.wars()).thenReturn(wm);
        ProtectionListener listener = new ProtectionListener(plugin);

        War war = new War(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        Player player = mock(Player.class);
        TownBlock tb = mock(TownBlock.class);
        WorldCoord wc = new WorldCoord("world", 0, 0);
        when(tb.getWorldCoord()).thenReturn(wc);
        when(wm.activeWarAt(wc)).thenReturn(war);
        when(wm.ownerSide(war, wc)).thenReturn(Side.DEFENDER);
        when(wm.sideOf(war, player)).thenReturn(Side.ATTACKER);

        TownyBuildEvent event = new TownyBuildEvent(player, mock(Location.class), Material.STONE, null, tb, false);
        listener.onBuild(event);

        assertTrue(event.isCancelled());
        assertTrue(event.getCancelMessage().contains("нельзя ставить"));
    }

    @Test
    void canPlaceTrueOverridesTownyDenial() {
        Settings s = TestSupport.settings();
        TownyConquest plugin = mock(TownyConquest.class);
        WarManager wm = mock(WarManager.class);
        when(plugin.settings()).thenReturn(s);
        when(plugin.wars()).thenReturn(wm);
        ProtectionListener listener = new ProtectionListener(plugin);

        War war = new War(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        Player player = mock(Player.class);
        TownBlock tb = mock(TownBlock.class);
        WorldCoord wc = new WorldCoord("world", 0, 0);
        when(tb.getWorldCoord()).thenReturn(wc);
        when(wm.activeWarAt(wc)).thenReturn(war);
        when(wm.ownerSide(war, wc)).thenReturn(Side.DEFENDER);
        when(wm.sideOf(war, player)).thenReturn(Side.ATTACKER);

        TownyBuildEvent event = new TownyBuildEvent(player, mock(Location.class), Material.STONE, null, tb, true);
        listener.onBuild(event);

        assertFalse(event.isCancelled());
    }

    @Test
    void canUseFalseDeniesForeignSwitch() {
        Settings s = TestSupport.settings(y -> y.set("protection.invaders.can-use", false));
        TownyConquest plugin = mock(TownyConquest.class);
        WarManager wm = mock(WarManager.class);
        when(plugin.settings()).thenReturn(s);
        when(plugin.wars()).thenReturn(wm);
        ProtectionListener listener = new ProtectionListener(plugin);

        War war = new War(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        Player player = mock(Player.class);
        TownBlock tb = mock(TownBlock.class);
        WorldCoord wc = new WorldCoord("world", 0, 0);
        when(tb.getWorldCoord()).thenReturn(wc);
        when(wm.activeWarAt(wc)).thenReturn(war);
        when(wm.ownerSide(war, wc)).thenReturn(Side.DEFENDER);
        when(wm.sideOf(war, player)).thenReturn(Side.ATTACKER);

        TownySwitchEvent event = new TownySwitchEvent(player, mock(Location.class),
                Material.OAK_DOOR, null, tb, false);
        listener.onSwitch(event);

        assertTrue(event.isCancelled());
        assertTrue(event.getCancelMessage().contains("нельзя использовать"));
    }

    @Test
    void ownPlacedBlockIsAllowedOnlyWhileMaterialMatches() {
        Settings s = TestSupport.settings();
        TownyConquest plugin = mock(TownyConquest.class);
        WarManager wm = mock(WarManager.class);
        when(plugin.settings()).thenReturn(s);
        when(plugin.wars()).thenReturn(wm);
        ProtectionListener listener = new ProtectionListener(plugin);

        War war = new War(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        Player player = mock(Player.class);
        TownBlock tb = mock(TownBlock.class);
        WorldCoord wc = new WorldCoord("world", 0, 0);
        when(tb.getWorldCoord()).thenReturn(wc);
        when(wm.activeWarAt(wc)).thenReturn(war);
        when(wm.ownerSide(war, wc)).thenReturn(Side.DEFENDER);
        when(wm.sideOf(war, player)).thenReturn(Side.ATTACKER);

        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        Location loc = mock(Location.class);
        when(loc.getWorld()).thenReturn(world);
        when(loc.getBlockX()).thenReturn(1);
        when(loc.getBlockY()).thenReturn(2);
        when(loc.getBlockZ()).thenReturn(3);
        String key = War.blockKey("world", 1, 2, 3);
        war.placed.put(key, Material.STONE);

        TownyDestroyEvent allowed = new TownyDestroyEvent(player, loc, Material.STONE, null, tb, true);
        listener.onDestroy(allowed);
        assertFalse(allowed.isCancelled());

        // Если блок в этом месте уже заменили другим материалом, старый учёт не даёт его ломать.
        war.placed.put(key, Material.STONE);
        TownyDestroyEvent stale = new TownyDestroyEvent(player, loc, Material.DIRT, null, tb, true);
        listener.onDestroy(stale);
        assertTrue(stale.isCancelled());
        assertFalse(war.placed.containsKey(key));
    }

    @Test
    void explosionKeepsTownyFilteredBlocksAndAddsOnlyWarBlocks() {
        Settings s = TestSupport.settings(y -> y.set("protection.explosions.immune-blocks", List.of("minecraft:bedrock")));
        TownyConquest plugin = mock(TownyConquest.class);
        WarManager wm = mock(WarManager.class);
        when(plugin.settings()).thenReturn(s);
        when(plugin.wars()).thenReturn(wm);
        ProtectionListener listener = new ProtectionListener(plugin);

        War war = new War(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        WorldCoord warCoord = mock(WorldCoord.class);
        WorldCoord wardCoord = mock(WorldCoord.class);
        WorldCoord outsideCoord = mock(WorldCoord.class);
        Block warBlock = mock(Block.class);
        Block immuneBlock = mock(Block.class);
        Block outsideBlock = mock(Block.class);
        when(warBlock.getType()).thenReturn(Material.STONE);
        when(immuneBlock.getType()).thenReturn(Material.BEDROCK);
        when(outsideBlock.getType()).thenReturn(Material.STONE);
        when(wm.activeWarAt(warCoord)).thenReturn(war);
        when(wm.activeWarAt(wardCoord)).thenReturn(war);
        when(wm.activeWarAt(outsideCoord)).thenReturn(null);

        try (MockedStatic<WorldCoord> wc = mockStatic(WorldCoord.class)) {
            wc.when(() -> WorldCoord.parseWorldCoord(warBlock)).thenReturn(warCoord);
            wc.when(() -> WorldCoord.parseWorldCoord(immuneBlock)).thenReturn(wardCoord);
            wc.when(() -> WorldCoord.parseWorldCoord(outsideBlock)).thenReturn(outsideCoord);

            TownyExplodingBlocksEvent event = new TownyExplodingBlocksEvent(
                    new ArrayList<>(List.of(warBlock, immuneBlock, outsideBlock)),
                    new ArrayList<>(List.of(outsideBlock)), null, null, null);
            listener.onExplodingBlocks(event);

            List<Block> result = event.getBlockList();
            assertTrue(result.contains(outsideBlock));
            assertTrue(result.contains(warBlock));
            assertFalse(result.contains(immuneBlock));
            org.junit.jupiter.api.Assertions.assertEquals(2, result.size());
        }
    }
}
