package ru.legendmine.antipiar.chat;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.config.PluginSettings;
import ru.legendmine.antipiar.metrics.PluginStatistics;
import ru.legendmine.antipiar.player.PlayerSnapshot;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Проверяет текст популярных команд личных сообщений до передачи команды обработчику. */
public final class PrivateMessageListener implements Listener {

    private final LegendAntiPiarPlugin plugin;
    private final AtomicReference<PluginSettings> settings;
    private final AdvertisementDetector detector;
    private final MessageNormalizer normalizer;

    public PrivateMessageListener(LegendAntiPiarPlugin plugin,
                                  AtomicReference<PluginSettings> settings,
                                  AdvertisementDetector detector,
                                  MessageNormalizer normalizer) {
        this.plugin = plugin;
        this.settings = settings;
        this.detector = detector;
        this.normalizer = normalizer;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrivateMessageCommand(PlayerCommandPreprocessEvent event) {
        PluginSettings current = settings.get();
        if (!current.privateMessageFilterEnabled()) {
            return;
        }

        String rawMessage = PrivateMessageParser.extractMessage(
                event.getMessage(), current.privateMessageCommandsWithTarget(),
                current.privateMessageCommandsWithoutTarget()
        );
        if (rawMessage == null || rawMessage.isBlank()) {
            return;
        }

        long startedAt = System.nanoTime();
        PluginStatistics statistics = plugin.statistics();
        statistics.messageChecked();
        try {
            Player player = event.getPlayer();
            UUID playerId = player.getUniqueId();
            PlayerSnapshot snapshot = plugin.playerStateCache().getSnapshot(playerId);
            boolean bypassAll = snapshot != null
                    ? snapshot.bypassAll()
                    : player.hasPermission(current.bypassPermission());
            if (bypassAll) {
                return;
            }

            DetectionReason detection = detector.detect(
                    normalizer.normalize(rawMessage),
                    current.blockIpAddresses(),
                    current.blockLinks(),
                    current.blockAdvertisementInvitations(),
                    current.allowedHosts(),
                    current.invitationTerms(),
                    current.serverContextTerms(),
                    current.blockedPhrases(),
                    normalizer
            );
            if (detection == null) {
                return;
            }

            event.setCancelled(true);
            statistics.messageBlocked();
            String reason = detection.name();
            String sample = current.saveIncidentSamples() ? limit(rawMessage, 160) : null;
            plugin.storage().submitIncident(playerId, player.getName(), reason, sample);
            player.sendMessage(plugin.language().get(languageKey(detection)));
        } catch (RuntimeException exception) {
            // Fail-open: ошибка фильтра не должна ломать работу команд личных сообщений.
            statistics.handlerError();
            plugin.getLogger().fine("Ошибка проверки личного сообщения: "
                    + exception.getClass().getSimpleName());
        } finally {
            statistics.recordProcessingTime(System.nanoTime() - startedAt);
        }
    }

    private static String languageKey(DetectionReason detection) {
        return switch (detection) {
            case IP_ADDRESS -> "chat.blocked-ip";
            case LINK -> "chat.blocked-link";
            case OBFUSCATED_ADDRESS -> "chat.blocked-obfuscated-address";
            case ADVERTISEMENT_INVITATION -> "chat.blocked-invitation";
            case BLOCKED_PHRASE -> "chat.blocked-phrase";
            case REPEATED_INVITATION -> "chat.blocked-repeated-invitation";
        };
    }

    private static String limit(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
