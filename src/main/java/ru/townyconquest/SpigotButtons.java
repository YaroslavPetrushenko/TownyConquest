package ru.townyconquest;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.entity.Player;

/** Clickable decision buttons for Spigot/Paper; loaded only when Player.spigot() exists. */
final class SpigotButtons {

    private SpigotButtons() { }

    static void sendDecisionButtons(Player player, String puppetLabel, String puppetHover, String puppetCommand,
                                    String annexLabel, String annexHover, String annexCommand) {
        TextComponent puppet = new TextComponent(puppetLabel);
        puppet.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, puppetCommand));
        puppet.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Text(puppetHover)));
        TextComponent annex = new TextComponent(annexLabel);
        annex.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, annexCommand));
        annex.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Text(annexHover)));
        player.spigot().sendMessage(puppet, new TextComponent("  "), annex);
    }
}
