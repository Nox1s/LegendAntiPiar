package ru.legendmine.antipiar.api.internal;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import ru.legendmine.antipiar.LegendAntiPiarPlugin;
import ru.legendmine.antipiar.alert.AlertDispatcher;
import ru.legendmine.antipiar.alert.AlertPayload;
import ru.legendmine.antipiar.alert.AlertPreferenceStore;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.ModerationContext;
import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.api.ModerationResult;
import ru.legendmine.antipiar.api.event.LegendChatBlockedEvent;
import ru.legendmine.antipiar.censor.CensorFilter;
import ru.legendmine.antipiar.censor.CensorPreferenceStore;
import ru.legendmine.antipiar.chat.AdvertisementDetector;
import ru.legendmine.antipiar.chat.ChatDeduplicator;
import ru.legendmine.antipiar.chat.DetectionMatch;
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
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Единый потокобезопасный движок модерации чата, команд, игровых поверхностей и внешнего API. */
public final class DefaultChatModerationService implements ChatModerationService {

    private static final long NOTIFICATION_COOLDOWN_NANOS = 1_000_000_000L;

    private final LegendAntiPiarPlugin plugin;
    private final AtomicReference<PluginSettings> settings;
    private final PlayerStateCache playerStateCache;
    private final AdvertisementDetector detector;
    private final MessageNormalizer normalizer;
    private final RepeatedInvitationTracker invitationTracker;
    private final ChatDeduplicator deduplicator;
    private final AsyncSqliteStorage storage;
    private final PluginStatistics statistics;
    private final LanguageManager language;
    private final CensorPreferenceStore censorPreferences;
    private final AlertPreferenceStore alertPreferences;
    private final CensorFilter censorFilter;
    private final AlertDispatcher alertDispatcher;
    private final ConcurrentMap<UUID, AtomicLong> notificationTimes = new ConcurrentHashMap<>();

    public DefaultChatModerationService(LegendAntiPiarPlugin plugin,
                                        AtomicReference<PluginSettings> settings,
                                        PlayerStateCache playerStateCache,
                                        AdvertisementDetector detector,
                                        MessageNormalizer normalizer,
                                        RepeatedInvitationTracker invitationTracker,
                                        ChatDeduplicator deduplicator,
                                        AsyncSqliteStorage storage,
                                        PluginStatistics statistics,
                                        LanguageManager language,
                                        CensorPreferenceStore censorPreferences,
                                        AlertPreferenceStore alertPreferences,
                                        CensorFilter censorFilter,
                                        AlertDispatcher alertDispatcher) {
        this.plugin = plugin;
        this.settings = settings;
        this.playerStateCache = playerStateCache;
        this.detector = detector;
        this.normalizer = normalizer;
        this.invitationTracker = invitationTracker;
        this.deduplicator = deduplicator;
        this.storage = storage;
        this.statistics = statistics;
        this.language = language;
        this.censorPreferences = censorPreferences;
        this.alertPreferences = alertPreferences;
        this.censorFilter = censorFilter;
        this.alertDispatcher = alertDispatcher;
    }

    @Override
    public ModerationResult moderate(UUID senderId, String senderName, String plainMessage) {
        return moderate(senderId, senderName, plainMessage, ModerationContext.publicChat());
    }

    public ModerationResult moderatePrivateMessage(UUID senderId, String senderName, String plainMessage) {
        return moderate(senderId, senderName, plainMessage, ModerationContext.privateMessage());
    }

    @Override
    public ModerationResult moderate(UUID senderId,
                                     String senderName,
                                     String plainMessage,
                                     ModerationContext context) {
        if (senderId == null || plainMessage == null) {
            return ModerationResult.pass();
        }
        ModerationContext effectiveContext = Objects.requireNonNullElseGet(context, ModerationContext::publicChat);

        long startedAt = System.nanoTime();
        if (effectiveContext.deduplicateRecent()) {
            ModerationResult cached = deduplicator.findRecent(senderId, plainMessage, startedAt);
            if (cached != null) {
                return cached;
            }
        }

        statistics.messageChecked();
        try {
            PluginSettings currentSettings = settings.get();
            PlayerSnapshot snapshot = playerStateCache.getSnapshot(senderId);
            String safeName = snapshot != null && snapshot.name() != null
                    ? snapshot.name()
                    : senderName == null || senderName.isBlank() ? "unknown" : senderName;

            boolean bypassAll = effectiveContext.respectBypass() && snapshot != null && snapshot.bypassAll();
            boolean bypassDelay = effectiveContext.respectBypass() && snapshot != null && snapshot.bypassDelay();

            if (!bypassAll && !bypassDelay && effectiveContext.checkNewPlayerDelay()
                    && playerStateCache.isNewPlayerRestricted(senderId, System.currentTimeMillis())) {
                ModerationResult result = handleBlocked(
                        senderId, safeName, effectiveContext,
                        ModerationReason.NEW_PLAYER_DELAY, "NEW_PLAYER_DELAY",
                        "new-player-delay", plainMessage, "chat.new-player-delay", startedAt
                );
                rememberIfNeeded(senderId, plainMessage, result, effectiveContext, startedAt);
                return result;
            }

            if (bypassAll) {
                if (effectiveContext.recordHistory() && currentSettings.saveMessageHistory()) {
                    storage.submitHistory(senderId, safeName, plainMessage);
                }
                ModerationResult bypassed = ModerationResult.bypassed(System.nanoTime() - startedAt);
                rememberIfNeeded(senderId, plainMessage, bypassed, effectiveContext, startedAt);
                return bypassed;
            }

            boolean shouldDetect = currentSettings.blockIpAddresses()
                    || currentSettings.blockLinks()
                    || currentSettings.blockAdvertisementInvitations()
                    || currentSettings.blockRepeatedInvitations()
                    || !currentSettings.blockedPhrases().isEmpty();

            if (!shouldDetect) {
                if (effectiveContext.recordHistory() && currentSettings.saveMessageHistory()) {
                    storage.submitHistory(senderId, safeName, plainMessage);
                }
                ModerationResult passed = ModerationResult.pass(System.nanoTime() - startedAt);
                rememberIfNeeded(senderId, plainMessage, passed, effectiveContext, startedAt);
                return passed;
            }

            String normalizedMessage = normalizer.normalize(plainMessage);
            DetectionMatch match = detector.detectDetailed(
                    normalizedMessage,
                    currentSettings.blockIpAddresses(),
                    currentSettings.blockLinks(),
                    currentSettings.blockAdvertisementInvitations(),
                    currentSettings.allowedHosts(),
                    currentSettings.invitationTerms(),
                    currentSettings.serverContextTerms(),
                    currentSettings.blockedPhrases(),
                    normalizer
            );

            if (match == null && currentSettings.blockRepeatedInvitations()
                    && detector.isStandaloneInvitation(normalizedMessage,
                    currentSettings.invitationTerms(), currentSettings.serverContextTerms(), normalizer)
                    && invitationTracker.record(senderId, System.nanoTime())) {
                match = new DetectionMatch(DetectionReason.REPEATED_INVITATION, normalizedMessage.strip());
            }

            if (match == null) {
                if (effectiveContext.recordHistory() && currentSettings.saveMessageHistory()) {
                    storage.submitHistory(senderId, safeName, plainMessage);
                }
                ModerationResult passed = ModerationResult.pass(System.nanoTime() - startedAt);
                rememberIfNeeded(senderId, plainMessage, passed, effectiveContext, startedAt);
                return passed;
            }

            DetectionReason detection = match.reason();
            ModerationResult blocked = handleBlocked(
                    senderId, safeName, effectiveContext,
                    toApiReason(detection), detection.name(),
                    match.matchedFragment(), plainMessage, languageKey(detection), startedAt
            );
            rememberIfNeeded(senderId, plainMessage, blocked, effectiveContext, startedAt);
            return blocked;
        } catch (RuntimeException exception) {
            statistics.handlerError();
            plugin.getLogger().fine("Ошибка модерации обработана без блокировки чата: "
                    + exception.getClass().getSimpleName());
            return ModerationResult.pass(System.nanoTime() - startedAt);
        } finally {
            statistics.recordProcessingTime(System.nanoTime() - startedAt);
        }
    }

    @Override
    public ModerationResult inspect(String plainMessage) {
        if (plainMessage == null || plainMessage.isBlank()) {
            return ModerationResult.pass();
        }
        long startedAt = System.nanoTime();
        PluginSettings currentSettings = settings.get();
        String normalizedMessage = normalizer.normalize(plainMessage);
        DetectionMatch match = detector.detectDetailed(
                normalizedMessage,
                currentSettings.blockIpAddresses(),
                currentSettings.blockLinks(),
                currentSettings.blockAdvertisementInvitations(),
                currentSettings.allowedHosts(),
                currentSettings.invitationTerms(),
                currentSettings.serverContextTerms(),
                currentSettings.blockedPhrases(),
                normalizer
        );
        long elapsed = System.nanoTime() - startedAt;
        if (match == null) {
            return ModerationResult.pass(elapsed);
        }
        DetectionReason detection = match.reason();
        return ModerationResult.blocked(
                toApiReason(detection),
                match.matchedFragment(),
                language.get(languageKey(detection)),
                elapsed
        );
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
    public Component censorComponent(Component message) {
        if (message == null) {
            return null;
        }
        return censorFilter.censor(message);
    }

    @Override
    public String censorText(String message) {
        if (message == null) {
            return null;
        }
        return censorFilter.censorPlainText(message);
    }

    @Override
    public boolean isCensorshipEnabled(UUID viewerId) {
        return viewerId != null && settings.get().censorEnabled()
                && censorPreferences.isEnabled(viewerId);
    }

    @Override
    public boolean isBypassed(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PlayerSnapshot snapshot = playerStateCache.getSnapshot(playerId);
        return snapshot != null && snapshot.bypassAll();
    }

    @Override
    public boolean isNewPlayerRestricted(UUID playerId) {
        return playerId != null && playerStateCache.isNewPlayerRestricted(playerId, System.currentTimeMillis());
    }

    @Override
    public boolean areAlertsEnabledFor(UUID adminId) {
        if (adminId == null) {
            return false;
        }
        PlayerSnapshot snapshot = playerStateCache.getSnapshot(adminId);
        return snapshot != null && snapshot.receiveAlerts() && !alertPreferences.isMuted(adminId);
    }

    public void cleanupNotificationCache() {
        long now = System.nanoTime();
        long expiration = now - 60_000_000_000L;
        notificationTimes.forEach((uuid, timestamp) -> {
            long lastNotification = timestamp.get();
            if (lastNotification != Long.MIN_VALUE && lastNotification < expiration) {
                notificationTimes.remove(uuid, timestamp);
            }
        });
        deduplicator.cleanup(now);
    }

    public void clear() {
        notificationTimes.clear();
        deduplicator.clear();
    }

    private void rememberIfNeeded(UUID senderId,
                                  String plainMessage,
                                  ModerationResult result,
                                  ModerationContext context,
                                  long startedAtNanos) {
        if (context.deduplicateRecent()) {
            deduplicator.remember(senderId, plainMessage, result, startedAtNanos);
        }
    }

    private ModerationResult handleBlocked(UUID senderId,
                                           String senderName,
                                           ModerationContext context,
                                           ModerationReason apiReason,
                                           String incidentCode,
                                           String matchedFragment,
                                           String rawMessage,
                                           String languageKey,
                                           long startedAtNanos) {
        Component denialMessage = language.get(languageKey);
        boolean shouldNotify = context.notifyPlayer();
        boolean shouldAlert = context.triggerAlerts();
        boolean shouldRecord = context.recordIncident();

        if (plugin != null && plugin.getServer() != null
                && LegendChatBlockedEvent.getHandlerList().getRegisteredListeners().length > 0) {
            boolean async = !plugin.getServer().isPrimaryThread();
            LegendChatBlockedEvent event = new LegendChatBlockedEvent(
                    async,
                    senderId,
                    senderName,
                    rawMessage,
                    context,
                    apiReason,
                    matchedFragment,
                    denialMessage,
                    shouldNotify,
                    shouldAlert,
                    shouldRecord
            );
            plugin.getServer().getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return ModerationResult.pass(System.nanoTime() - startedAtNanos);
            }
            denialMessage = event.denialMessage();
            shouldNotify = event.shouldNotifyPlayer();
            shouldAlert = event.shouldTriggerAlerts();
            shouldRecord = event.shouldRecordIncident();
        }

        statistics.messageBlocked();
        if (shouldRecord) {
            String sample = apiReason != ModerationReason.NEW_PLAYER_DELAY && settings.get().saveIncidentSamples()
                    ? limit(rawMessage, 160)
                    : null;
            storage.submitIncident(senderId, senderName, incidentCode, sample);
        }
        if (shouldNotify && denialMessage != null && tryAcquireNotification(senderId)) {
            notifyPlayer(senderId, denialMessage);
        }
        if (shouldAlert) {
            alertDispatcher.dispatch(new AlertPayload(
                    senderId,
                    senderName,
                    context.channelType(),
                    context.channelDisplayName(),
                    apiReason,
                    matchedFragment,
                    rawMessage,
                    Instant.now()
            ));
        }

        return ModerationResult.blocked(
                apiReason,
                matchedFragment,
                denialMessage,
                System.nanoTime() - startedAtNanos
        );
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
        if (plugin == null || plugin.getServer() == null) {
            return;
        }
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
