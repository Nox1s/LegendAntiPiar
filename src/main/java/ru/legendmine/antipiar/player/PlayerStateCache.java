package ru.legendmine.antipiar.player;

import org.bukkit.entity.Player;
import ru.legendmine.antipiar.config.PluginSettings;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Bukkit Player читается только из синхронных lifecycle-событий.
 * В AsyncChatEvent используются исключительно UUID и immutable snapshot из concurrent-кэша.
 */
public final class PlayerStateCache {

    private final ConcurrentMap<UUID, PlayerSnapshot> snapshots = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Long> newPlayerRestrictions = new ConcurrentHashMap<>();
    private final Set<UUID> alertSubscribers = ConcurrentHashMap.newKeySet();

    public void onJoin(Player player, PluginSettings settings) {
        refresh(player, settings);

        if (settings.newPlayerDelayMillis() <= 0) {
            newPlayerRestrictions.remove(player.getUniqueId());
            return;
        }

        long now = System.currentTimeMillis();
        boolean playedBefore = player.hasPlayedBefore();
        long firstPlayed = player.getFirstPlayed();
        if (!playedBefore && firstPlayed <= 0L) {
            // При первом входе статистика профиля может ещё не содержать сохранённую дату.
            firstPlayed = now;
        } else if (playedBefore && firstPlayed <= 0L) {
            // Не ограничиваем старые аккаунты, если сервер не предоставляет дату первого входа.
            newPlayerRestrictions.remove(player.getUniqueId());
            return;
        }

        long restrictedUntil = firstPlayed + settings.newPlayerDelayMillis();
        if (restrictedUntil > now) {
            // Время первого входа берётся из профиля сервера и переживает рестарт плагина/сервера.
            newPlayerRestrictions.put(player.getUniqueId(), restrictedUntil);
        } else {
            newPlayerRestrictions.remove(player.getUniqueId());
        }
    }

    public void refresh(Player player, PluginSettings settings) {
        UUID uuid = player.getUniqueId();
        boolean receiveAlerts = player.hasPermission(settings.alertsPermission());
        PlayerSnapshot snapshot = new PlayerSnapshot(
                player.getName(),
                player.hasPermission(settings.bypassPermission()),
                player.hasPermission(settings.bypassDelayPermission()),
                receiveAlerts
        );
        snapshots.put(uuid, snapshot);
        if (receiveAlerts) {
            alertSubscribers.add(uuid);
        } else {
            alertSubscribers.remove(uuid);
        }
    }

    public PlayerSnapshot getSnapshot(UUID uuid) {
        return snapshots.get(uuid);
    }

    public Set<UUID> alertSubscribers() {
        return Set.copyOf(alertSubscribers);
    }

    public boolean isNewPlayerRestricted(UUID uuid, long nowMillis) {
        Long restrictedUntil = newPlayerRestrictions.get(uuid);
        if (restrictedUntil == null) {
            return false;
        }

        if (nowMillis >= restrictedUntil) {
            newPlayerRestrictions.remove(uuid, restrictedUntil);
            return false;
        }
        return true;
    }

    public void onQuit(UUID uuid) {
        snapshots.remove(uuid);
        alertSubscribers.remove(uuid);
        // Активное ограничение намеренно остаётся до истечения срока: relog не снимает cooldown.
        isNewPlayerRestricted(uuid, System.currentTimeMillis());
    }

    public void cleanupExpiredRestrictions() {
        long now = System.currentTimeMillis();
        newPlayerRestrictions.forEach((uuid, until) -> {
            if (now >= until) {
                newPlayerRestrictions.remove(uuid, until);
            }
        });
    }

    public void clear() {
        snapshots.clear();
        alertSubscribers.clear();
        newPlayerRestrictions.clear();
    }
}
