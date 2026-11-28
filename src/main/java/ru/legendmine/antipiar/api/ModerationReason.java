package ru.legendmine.antipiar.api;

/** Причина, по которой сообщение было отклонено фильтром LegendAntiPiar. */
public enum ModerationReason {
    NONE,
    NEW_PLAYER_DELAY,
    IP_ADDRESS,
    LINK,
    OBFUSCATED_ADDRESS,
    ADVERTISEMENT_INVITATION,
    BLOCKED_PHRASE,
    REPEATED_INVITATION
}
