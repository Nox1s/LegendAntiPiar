package ru.legendmine.antipiar.alert;

import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.config.PluginSettings;
import ru.legendmine.antipiar.language.LanguageManager;
import ru.legendmine.antipiar.player.PlayerStateCache;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Единый диспетчер оповещений для онлайн-администраторов и Discord Webhook. */
public final class AlertDispatcher implements AutoCloseable {

    private final LegendAntiPiarPlugin plugin;
    private final AtomicReference<PluginSettings> settings;
    private final PlayerStateCache playerStateCache;
    private final AlertPreferenceStore alertPreferences;
    private final LanguageManager language;
    private final DiscordWebhookSender discordSender;
    private final ConcurrentMap<UUID, AtomicLong> alertCooldowns = new ConcurrentHashMap<>();

    public AlertDispatcher(LegendAntiPiarPlugin plugin,
                           AtomicReference<PluginSettings> settings,
                           PlayerStateCache playerStateCache,
                           AlertPreferenceStore alertPreferences,
                           LanguageManager language) {
        this.plugin = plugin;
        this.settings = settings;
        this.playerStateCache = playerStateCache;
        this.alertPreferences = alertPreferences;
        this.language = language;
        this.discordSender = new DiscordWebhookSender(plugin.getLogger());
    }

    public void dispatch(AlertPayload payload) {
        if (payload.reason() == ModerationReason.NONE) {
            return;
        }
        PluginSettings current = settings.get();
        if (current.ignoreNewPlayerDelayAlerts()
                && payload.reason() == ModerationReason.NEW_PLAYER_DELAY) {
            return;
        }
        if (!current.inGameAlertEnabled() && !current.discordAlertEnabled()) {
            return;
        }
        if (!tryAcquireCooldown(payload.playerId(), current.alertCooldownMillis())) {
            return;
        }

        if (current.inGameAlertEnabled()) {
            sendInGameAlerts(payload, current);
        }
        if (current.discordAlertEnabled()) {
            discordSender.sendAsync(payload, current);
        }
    }

    private void sendInGameAlerts(AlertPayload payload, PluginSettings current) {
        Set<UUID> recipients = playerStateCache.alertSubscribers();
        if (recipients.isEmpty()) {
            return;
        }

        String rawMessage = payload.rawMessage();
        String sample = rawMessage.length() <= 64
                ? rawMessage
                : rawMessage.substring(0, 64) + "...";
        String trigger = payload.matchedFragment().isBlank()
                ? "авто-фильтр"
                : limit(payload.matchedFragment(), 32);

        Component alertComponent = language.renderTemplate("alerts.in-game", Map.of(
                "player", payload.playerName(),
                "channel", payload.channelDisplayName(),
                "reason", formatReason(payload.reason()),
                "trigger", trigger,
                "sample", sample,
                "full_message", rawMessage
        ));

        Sound sound = current.inGameAlertSound();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (UUID adminId : recipients) {
                if (alertPreferences.isMuted(adminId)) {
                    continue;
                }
                Player admin = plugin.getServer().getPlayer(adminId);
                if (admin == null || !admin.isOnline()) {
                    continue;
                }
                if (!admin.hasPermission(current.alertsPermission())) {
                    continue;
                }
                admin.sendMessage(alertComponent);
                if (sound != null) {
                    admin.playSound(admin.getLocation(), sound, 0.6f, 1.2f);
                }
            }
        });
    }

    private boolean tryAcquireCooldown(UUID playerId, long cooldownMillis) {
        if (cooldownMillis <= 0L) {
            return true;
        }
        long now = System.nanoTime();
        long cooldownNanos = cooldownMillis * 1_000_000L;
        AtomicLong lastTime = alertCooldowns.computeIfAbsent(playerId, ignored -> new AtomicLong(Long.MIN_VALUE));
        while (true) {
            long prev = lastTime.get();
            if (prev != Long.MIN_VALUE && now - prev < cooldownNanos) {
                return false;
            }
            if (lastTime.compareAndSet(prev, now)) {
                return true;
            }
        }
    }

    public void cleanup() {
        long expireBefore = System.nanoTime() - 60_000_000_000L;
        alertCooldowns.forEach((uuid, time) -> {
            long value = time.get();
            if (value != Long.MIN_VALUE && value < expireBefore) {
                alertCooldowns.remove(uuid, time);
            }
        });
    }

    private static String limit(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength) + "...";
    }

    private static String formatReason(ModerationReason reason) {
        return switch (reason) {
            case IP_ADDRESS -> "IP-адрес";
            case LINK -> "Ссылка";
            case OBFUSCATED_ADDRESS -> "Скрытый адрес";
            case ADVERTISEMENT_INVITATION -> "Реклама / приглашение";
            case BLOCKED_PHRASE -> "Запрещённая фраза";
            case REPEATED_INVITATION -> "Спам приглашениями";
            case NEW_PLAYER_DELAY -> "Задержка новичка";
            case NONE -> "Без причины";
        };
    }

    @Override
    public void close() {
        alertCooldowns.clear();
        discordSender.close();
    }
}
