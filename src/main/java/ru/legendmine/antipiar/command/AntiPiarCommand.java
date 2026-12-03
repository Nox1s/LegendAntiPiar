package ru.legendmine.antipiar.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.metrics.PluginStatistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AntiPiarCommand implements CommandExecutor, TabCompleter {

    private final LegendAntiPiarPlugin plugin;

    public AntiPiarCommand(LegendAntiPiarPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender,
                             Command command,
                             String label,
                             String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("alerts")) {
            return handleAlertsToggle(sender);
        }

        if (!sender.hasPermission("legendantipiar.admin")) {
            sender.sendMessage(plugin.language().get("admin.no-permission"));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(plugin.language().get("admin.usage"));
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                plugin.reloadPluginSettings();
                sender.sendMessage(plugin.language().get("admin.reloaded"));
            }
            case "refresh" -> {
                plugin.refreshOnlinePlayerPermissions();
                sender.sendMessage(plugin.language().get("admin.refreshed"));
            }
            case "stats" -> sendStatistics(sender);
            default -> {
                sender.sendMessage(plugin.language().get("admin.unknown-subcommand"));
                sender.sendMessage(plugin.language().get("admin.usage"));
            }
        }
        return true;
    }

    private boolean handleAlertsToggle(CommandSender sender) {
        String alertsPerm = plugin.settings().alertsPermission();
        if (!sender.hasPermission("legendantipiar.admin") && !sender.hasPermission(alertsPerm)) {
            sender.sendMessage(plugin.language().get("admin.no-permission"));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.language().get("admin.alerts-player-only"));
            return true;
        }
        boolean enabled = plugin.alertPreferences().toggle(player);
        player.sendMessage(plugin.language().get(enabled ? "admin.alerts-enabled" : "admin.alerts-disabled"));
        return true;
    }

    private void sendStatistics(CommandSender sender) {
        PluginStatistics.Snapshot stats = plugin.statistics().snapshot();
        sender.sendMessage(plugin.language().get("admin.stats-header"));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-checked",
                Map.of("checked", Long.toString(stats.checkedMessages()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-blocked",
                Map.of("blocked", Long.toString(stats.blockedMessages()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-average",
                Map.of("average", String.format(Locale.ROOT, "%.4f", stats.averageMillis()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-maximum",
                Map.of("maximum", String.format(Locale.ROOT, "%.4f", stats.maximumMillis()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-p50",
                Map.of("p50", String.format(Locale.ROOT, "%.4f", stats.p50Millis()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-p95",
                Map.of("p95", String.format(Locale.ROOT, "%.4f", stats.p95Millis()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-p99",
                Map.of("p99", String.format(Locale.ROOT, "%.4f", stats.p99Millis()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-incident-queue",
                Map.of("incident_queue", Integer.toString(plugin.storage().incidentQueueSize()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-history-queue",
                Map.of("history_queue", Integer.toString(plugin.storage().historyQueueSize()))));
        sender.sendMessage(plugin.language().getReplacing("admin.stats-dropped",
                Map.of("dropped", Long.toString(plugin.storage().droppedRecords()))));

        if (stats.handlerErrors() > 0) {
            sender.sendMessage(Component.text("Ошибки внутренней проверки: " + stats.handlerErrors(), NamedTextColor.RED));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender,
                                      Command command,
                                      String alias,
                                      String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        List<String> available = new ArrayList<>();
        if (sender.hasPermission("legendantipiar.admin")) {
            available.add("reload");
            available.add("refresh");
            available.add("stats");
            available.add("alerts");
        } else if (sender.hasPermission(plugin.settings().alertsPermission())) {
            available.add("alerts");
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return available.stream()
                .filter(value -> value.startsWith(prefix))
                .toList();
    }
}
