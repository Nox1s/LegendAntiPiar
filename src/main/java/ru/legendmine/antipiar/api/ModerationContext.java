package ru.legendmine.antipiar.api;

import java.util.Objects;

/**
 * Неизменяемый контекст проверки сообщения для гибкой интеграции со сторонними плагинами.
 * Позволяет управлять каналом, правом обхода, задержкой новичка, записью в БД и алертами.
 */
public final class ModerationContext {

    private static final ModerationContext PUBLIC_CHAT = builder(ChannelType.PUBLIC_CHAT)
            .recordHistory(true)
            .deduplicateRecent(true)
            .build();

    private static final ModerationContext PRIVATE_MESSAGE = builder(ChannelType.PRIVATE_MESSAGE)
            .recordHistory(false)
            .deduplicateRecent(true)
            .build();

    private static final ModerationContext SIGN = builder(ChannelType.SIGN)
            .checkNewPlayerDelay(false)
            .recordHistory(false)
            .build();

    private static final ModerationContext BOOK = builder(ChannelType.BOOK)
            .checkNewPlayerDelay(false)
            .recordHistory(false)
            .build();

    private static final ModerationContext DRY_RUN = builder(ChannelType.CUSTOM)
            .channelDisplayName("Dry-Run")
            .checkNewPlayerDelay(false)
            .respectBypass(false)
            .notifyPlayer(false)
            .triggerAlerts(false)
            .recordIncident(false)
            .recordHistory(false)
            .deduplicateRecent(false)
            .build();

    private final ChannelType channelType;
    private final String channelDisplayName;
    private final boolean checkNewPlayerDelay;
    private final boolean respectBypass;
    private final boolean notifyPlayer;
    private final boolean triggerAlerts;
    private final boolean recordIncident;
    private final boolean recordHistory;
    private final boolean deduplicateRecent;

    private ModerationContext(Builder builder) {
        this.channelType = builder.channelType;
        this.channelDisplayName = builder.channelDisplayName == null || builder.channelDisplayName.isBlank()
                ? builder.channelType.defaultDisplayName()
                : builder.channelDisplayName.trim();
        this.checkNewPlayerDelay = builder.checkNewPlayerDelay;
        this.respectBypass = builder.respectBypass;
        this.notifyPlayer = builder.notifyPlayer;
        this.triggerAlerts = builder.triggerAlerts;
        this.recordIncident = builder.recordIncident;
        this.recordHistory = builder.recordHistory;
        this.deduplicateRecent = builder.deduplicateRecent;
    }

    public static ModerationContext publicChat() {
        return PUBLIC_CHAT;
    }

    public static ModerationContext privateMessage() {
        return PRIVATE_MESSAGE;
    }

    public static ModerationContext sign() {
        return SIGN;
    }

    public static ModerationContext book() {
        return BOOK;
    }

    public static ModerationContext dryRun() {
        return DRY_RUN;
    }

    public static ModerationContext command(String commandName) {
        String label = commandName == null || commandName.isBlank()
                ? ChannelType.COMMAND.defaultDisplayName()
                : "Команда /" + commandName.trim();
        return builder(ChannelType.COMMAND)
                .channelDisplayName(label)
                .recordHistory(false)
                .deduplicateRecent(true)
                .build();
    }

    public static ModerationContext channel(String channelDisplayName) {
        return builder(ChannelType.CHANNEL_CHAT)
                .channelDisplayName(channelDisplayName)
                .recordHistory(true)
                .build();
    }

    public static Builder builder(ChannelType channelType) {
        return new Builder(channelType);
    }

    public ChannelType channelType() {
        return channelType;
    }

    public String channelDisplayName() {
        return channelDisplayName;
    }

    public boolean checkNewPlayerDelay() {
        return checkNewPlayerDelay;
    }

    public boolean respectBypass() {
        return respectBypass;
    }

    public boolean notifyPlayer() {
        return notifyPlayer;
    }

    public boolean triggerAlerts() {
        return triggerAlerts;
    }

    public boolean recordIncident() {
        return recordIncident;
    }

    public boolean recordHistory() {
        return recordHistory;
    }

    public boolean deduplicateRecent() {
        return deduplicateRecent;
    }

    public static final class Builder {
        private final ChannelType channelType;
        private String channelDisplayName;
        private boolean checkNewPlayerDelay = true;
        private boolean respectBypass = true;
        private boolean notifyPlayer = true;
        private boolean triggerAlerts = true;
        private boolean recordIncident = true;
        private boolean recordHistory = false;
        private boolean deduplicateRecent = false;

        private Builder(ChannelType channelType) {
            this.channelType = Objects.requireNonNull(channelType, "channelType");
            this.channelDisplayName = channelType.defaultDisplayName();
        }

        public Builder channelDisplayName(String channelDisplayName) {
            this.channelDisplayName = channelDisplayName;
            return this;
        }

        public Builder checkNewPlayerDelay(boolean checkNewPlayerDelay) {
            this.checkNewPlayerDelay = checkNewPlayerDelay;
            return this;
        }

        public Builder respectBypass(boolean respectBypass) {
            this.respectBypass = respectBypass;
            return this;
        }

        public Builder notifyPlayer(boolean notifyPlayer) {
            this.notifyPlayer = notifyPlayer;
            return this;
        }

        public Builder triggerAlerts(boolean triggerAlerts) {
            this.triggerAlerts = triggerAlerts;
            return this;
        }

        public Builder recordIncident(boolean recordIncident) {
            this.recordIncident = recordIncident;
            return this;
        }

        public Builder recordHistory(boolean recordHistory) {
            this.recordHistory = recordHistory;
            return this;
        }

        public Builder deduplicateRecent(boolean deduplicateRecent) {
            this.deduplicateRecent = deduplicateRecent;
            return this;
        }

        public ModerationContext build() {
            return new ModerationContext(this);
        }
    }
}
