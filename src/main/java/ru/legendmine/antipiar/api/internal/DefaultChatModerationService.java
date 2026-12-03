package ru.legendmine.antipiar.api.internal;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.alert.AlertDispatcher;
import ru.legendmine.antipiar.alert.AlertPayload;
import ru.legendmine.antipiar.alert.AlertPayload.ModerationSource;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.api.ModerationResult;
import ru.legendmine.antipiar.censor.CensorFilter;
import ru.legendmine.antipiar.censor.CensorPreferenceStore;
import ru.legendmine.antipiar.chat.AdvertisementDetector;
import ru.legendmine.antipiar.chat.DetectionReason;
import ru.legendmine.antipiar.chat.MessageNormalizer;
import ru.legendmine.antipiar.chat.RepeatedInvitationTracker;
import ru.legendmine.antipiar.config.PluginSettings;
import ru.legendmine.antipiar.language.LanguageManager;
import ru.legendmine.antipiar.metrics.PluginStatistics;
import ru.legendmine.antipiar.player.PlayerSnapshot;
import ru.legendmine.antipiar.player.PlayerStateCache;
import ru.legendmine.antipiar.storage.AsyncSqliteStorage;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Единый потокобезопасный движок для встроенных событий, личных сообщений и внешних чат-плагинов. */
public final class DefaultChatModerationService implements ChatModerationService {

    private static final long NOTIFICATION_COOLDOWN_NANOS = 1_000_000_000L;

    private final LegendAntiPiarPlugin plugin;
    private final AtomicReference<PluginSettings> settings;
    private final PlayerStateCache playerStateCache;
    private final AdvertisementDetector detector;
    private final MessageNormalizer normalizer;
    private final RepeatedInvitationTracker invitationTracker;
    private final AsyncSqliteStorage storage;
    private final PluginStatistics statistics;
    private final LanguageManager language;
    private final CensorPreferenceStore censorPreferences;
    private final CensorFilter censorFilter;
    private final AlertDispatcher alertDispatcher;
    private final ConcurrentMap<UUID, AtomicLong> notificationTimes = new ConcurrentHashMap<>();

    public DefaultChatModerationService(LegendAntiPiarPlugin plugin,
                                        AtomicReference<PluginSettings> settings,
                                        PlayerStateCache playerStateCache,
                                        AdvertisementDetector detector,
                                        MessageNormalizer normalizer,
                                        RepeatedInvitationTracker invitationTracker,
                                        AsyncSqliteStorage storage,
                                        PluginStatistics statistics,
                                        LanguageManager language,
                                        CensorPreferenceStore censorPreferences,
                                        CensorFilter censorFilter,
                                        AlertDispatcher alertDispatcher) {
        this.plugin = plugin;
        this.settings = settings;
        this.playerStateCache = playerStateCache;
        this.detector = detector;
        this.normalizer = normalizer;
        this.invitationTracker = invitationTracker;
        this.storage = storage;
        this.statistics = statistics;
        this.language = language;
        this.censorPreferences = censorPreferences;
        this.censorFilter = censorFilter;
        this.alertDispatcher = alertDispatcher;
    }

    @Override
    public ModerationResult moderate(UUID senderId, String senderName, String plainMessage) {
        return moderateInternal(senderId, senderName, plainMessage, ModerationSource.PUBLIC_CHAT);
    }

    /** Единая точка проверки личных сообщений с сохранением инцидентов и рассылкой алертов. */
    public ModerationResult moderatePrivateMessage(UUID senderId, String senderName, String plainMessage) {
        return moderateInternal(senderId, senderName, plainMessage, ModerationSource.PRIVATE_MESSAGE);
    }

    private ModerationResult moderateInternal(UUID senderId,
                                              String senderName,
                                              String plainMessage,
                                              ModerationSource source) {
        if (senderId == null || plainMessage == null) {
            return ModerationResult.pass();
        }

        long startedAt = System.nanoTime();
        statistics.messageChecked();
        try {
            PluginSettings currentSettings = settings.get();
            PlayerSnapshot snapshot = playerStateCache.getSnapshot(senderId);
            String safeName = snapshot != null && snapshot.name() != null
                    ? snapshot.name()
                    : senderName == null || senderName.isBlank() ? "unknown" : senderName;

            boolean bypassAll = snapshot != null && snapshot.bypassAll();
            boolean bypassDelay = snapshot != null && snapshot.bypassDelay();
            if (!bypassAll && !bypassDelay
                    && playerStateCache.isNewPlayerRestricted(senderId, System.currentTimeMillis())) {
                return block(senderId, safeName, source, "NEW_PLAYER_DELAY", plainMessage,
                        ModerationReason.NEW_PLAYER_DELAY, "chat.new-player-delay");
            }

            boolean shouldDetect = !bypassAll && (currentSettings.blockIpAddresses()
                    || currentSettings.blockLinks()
                    || currentSettings.blockAdvertisementInvitations()
                    || currentSettings.blockRepeatedInvitations()
                    || !currentSettings.blockedPhrases().isEmpty());

            if (bypassAll) {
                if (source == ModerationSource.PUBLIC_CHAT && currentSettings.saveMessageHistory()) {
                    storage.submitHistory(senderId, safeName, plainMessage);
                }
                return ModerationResult.pass();
            }
            if (!shouldDetect && (source != ModerationSource.PUBLIC_CHAT || !currentSettings.saveMessageHistory())) {
                return ModerationResult.pass();
            }

            String normalizedMessage = normalizer.normalize(plainMessage);
            DetectionReason detection = shouldDetect
                    ? detector.detect(
                            normalizedMessage,
                            currentSettings.blockIpAddresses(),
                            currentSettings.blockLinks(),
                            currentSettings.blockAdvertisementInvitations(),
                            currentSettings.allowedHosts(),
                            currentSettings.invitationTerms(),
                            currentSettings.serverContextTerms(),
                            currentSettings.blockedPhrases(),
                            normalizer
                    )
                    : null;

            if (detection == null && currentSettings.blockRepeatedInvitations()
                    && detector.isStandaloneInvitation(normalizedMessage,
                    currentSettings.invitationTerms(), currentSettings.serverContextTerms(), normalizer)
                    && invitationTracker.record(senderId, System.nanoTime())) {
                detection = DetectionReason.REPEATED_INVITATION;
            }

            if (detection == null) {
                if (source == ModerationSource.PUBLIC_CHAT && currentSettings.saveMessageHistory()) {
                    storage.submitHistory(senderId, safeName, plainMessage);
                }
                return ModerationResult.pass();
            }

            return block(senderId, safeName, source, detection.name(), plainMessage,
                    toApiReason(detection), languageKey(detection));
        } catch (RuntimeException exception) {
            // Fail-open: ошибка фильтра не должна ломать чат или команды личных сообщений.
            statistics.handlerError();
            plugin.getLogger().fine("Ошибка модерации обработана без блокировки чата: "
                    + exception.getClass().getSimpleName());
            return ModerationResult.pass();
        } finally {
            statistics.recordProcessingTime(System.nanoTime() - startedAt);
        }
    }

    @Override
    public Component censorFor(UUID viewerId, Component message) {
        if (message == null || !isCensorshipEnabled(viewerId)) {
            return message;
        }
        return censorFilter.censor(message);
    }

    @Override
    public String censorFor(UUID viewerId, String message) {
        if (message == null || !isCensorshipEnabled(viewerId)) {
            return message;
        }
        return censorFilter.censorPlainText(message);
    }

    @Override
    public boolean isCensorshipEnabled(UUID viewerId) {
        return viewerId != null && settings.get().censorEnabled()
                && censorPreferences.isEnabled(viewerId);
    }

    public void cleanupNotificationCache() {
        long expiration = System.nanoTime() - 60_000_000_000L;
        notificationTimes.forEach((uuid, timestamp) -> {
            long lastNotification = timestamp.get();
            if (lastNotification != Long.MIN_VALUE && lastNotification < expiration) {
                notificationTimes.remove(uuid, timestamp);
            }
        });
    }

    public void clear() {
        notificationTimes.clear();
    }

    private ModerationResult block(UUID senderId,
                                   String senderName,
                                   ModerationSource source,
                                   String reason,
                                   String rawMessage,
                                   ModerationReason apiReason,
                                   String languageKey) {
        statistics.messageBlocked();
        String sample = apiReason != ModerationReason.NEW_PLAYER_DELAY && settings.get().saveIncidentSamples()
                ? limit(rawMessage, 160)
                : null;
        storage.submitIncident(senderId, senderName, reason, sample);
        if (tryAcquireNotification(senderId)) {
            notifyPlayer(senderId, language.get(languageKey));
        }
        alertDispatcher.dispatch(new AlertPayload(
                senderId,
                senderName,
                source,
                apiReason,
                rawMessage,
                Instant.now()
        ));
        return ModerationResult.blocked(apiReason);
    }

    private boolean tryAcquireNotification(UUID playerId) {
        AtomicLong timestamp = notificationTimes.computeIfAbsent(playerId,
                ignored -> new AtomicLong(Long.MIN_VALUE));
        long now = System.nanoTime();
        while (true) {
            long previous = timestamp.get();
            if (previous != Long.MIN_VALUE && now - previous < NOTIFICATION_COOLDOWN_NANOS) {
                return false;
            }
            if (timestamp.compareAndSet(previous, now)) {
                return true;
            }
        }
    }

    private void notifyPlayer(UUID playerId, Component message) {
        // В том числе при вызове из стороннего async-чат-плагина: Bukkit API только на основном потоке.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player player = plugin.getServer().getPlayer(playerId);
            if (player != null && player.isOnline()) {
                player.sendMessage(message);
            }
        });
    }

    private static ModerationReason toApiReason(DetectionReason reason) {
        return switch (reason) {
            case IP_ADDRESS -> ModerationReason.IP_ADDRESS;
            case LINK -> ModerationReason.LINK;
            case OBFUSCATED_ADDRESS -> ModerationReason.OBFUSCATED_ADDRESS;
            case ADVERTISEMENT_INVITATION -> ModerationReason.ADVERTISEMENT_INVITATION;
            case BLOCKED_PHRASE -> ModerationReason.BLOCKED_PHRASE;
            case REPEATED_INVITATION -> ModerationReason.REPEATED_INVITATION;
        };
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
