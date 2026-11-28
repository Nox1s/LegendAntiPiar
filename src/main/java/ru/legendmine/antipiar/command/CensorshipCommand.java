package ru.legendmine.antipiar.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;

/** Персональный переключатель отображения нецензурной лексики. */
public final class CensorshipCommand implements CommandExecutor {

    private final LegendAntiPiarPlugin plugin;

    public CensorshipCommand(LegendAntiPiarPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.language().get("censor.player-only"));
            return true;
        }
        if (!plugin.settings().censorEnabled()) {
            player.sendMessage(plugin.language().get("censor.disabled-by-server"));
            return true;
        }

        boolean enabled = plugin.censorPreferences().toggle(player);
        player.sendMessage(plugin.language().get(enabled ? "censor.enabled" : "censor.disabled"));
        return true;
    }
}
