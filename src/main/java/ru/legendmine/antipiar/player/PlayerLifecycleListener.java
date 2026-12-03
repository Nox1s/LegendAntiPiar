package ru.legendmine.antipiar.player;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.alert.AlertPreferenceStore;
import ru.legendmine.antipiar.censor.CensorPreferenceStore;
import ru.legendmine.antipiar.chat.RepeatedInvitationTracker;

public final class PlayerLifecycleListener implements Listener {

    private final LegendAntiPiarPlugin plugin;
    private final PlayerStateCache cache;
    private final RepeatedInvitationTracker invitationTracker;
    private final CensorPreferenceStore censorPreferences;
    private final AlertPreferenceStore alertPreferences;

    public PlayerLifecycleListener(LegendAntiPiarPlugin plugin,
                                   PlayerStateCache cache,
                                   RepeatedInvitationTracker invitationTracker,
                                   CensorPreferenceStore censorPreferences,
                                   AlertPreferenceStore alertPreferences) {
        this.plugin = plugin;
        this.cache = cache;
        this.invitationTracker = invitationTracker;
        this.censorPreferences = censorPreferences;
        this.alertPreferences = alertPreferences;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        cache.onJoin(player, plugin.settings());
        censorPreferences.load(player);
        alertPreferences.load(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        var playerId = event.getPlayer().getUniqueId();
        cache.onQuit(playerId);
        invitationTracker.reset(playerId);
        censorPreferences.unload(playerId);
        alertPreferences.unload(playerId);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        cache.refresh(player, plugin.settings());
    }
}
