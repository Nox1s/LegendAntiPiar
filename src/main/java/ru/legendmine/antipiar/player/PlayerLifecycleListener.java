package ru.legendmine.antipiar.player;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.chat.RepeatedInvitationTracker;
import ru.legendmine.antipiar.censor.CensorPreferenceStore;

public final class PlayerLifecycleListener implements Listener {

    private final LegendAntiPiarPlugin plugin;
    private final PlayerStateCache cache;
    private final RepeatedInvitationTracker invitationTracker;
    private final CensorPreferenceStore censorPreferences;

    public PlayerLifecycleListener(LegendAntiPiarPlugin plugin,
                                   PlayerStateCache cache,
                                   RepeatedInvitationTracker invitationTracker,
                                   CensorPreferenceStore censorPreferences) {
        this.plugin = plugin;
        this.cache = cache;
        this.invitationTracker = invitationTracker;
        this.censorPreferences = censorPreferences;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        cache.onJoin(event.getPlayer(), plugin.settings());
        censorPreferences.load(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        cache.onQuit(event.getPlayer().getUniqueId());
        invitationTracker.reset(event.getPlayer().getUniqueId());
        censorPreferences.unload(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        cache.refresh(player, plugin.settings());
    }
}
