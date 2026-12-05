package ru.legendmine.antipiar.api.event;

import net.kyori.adventure.text.Component;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import ru.legendmine.antipiar.api.ModerationContext;
import ru.legendmine.antipiar.api.ModerationReason;

import java.util.Objects;
import java.util.UUID;

/**
 * Событие блокировки сообщения фильтром LegendAntiPiar.
 * Может вызываться как в async chat-потоке, так и на основном потоке сервера (проверяйте {@link #isAsynchronous()}).
 *
 * <p>Если сторонний плагин вызывает {@link #setCancelled(true)}, блокировка отменяется
 * и сообщение пропускается без записи инцидента и без отправки алертов.</p>
 */
public final class LegendChatBlockedEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID senderId;
    private final String senderName;
    private final String plainMessage;
    private final ModerationContext context;
    private final ModerationReason reason;
    private final String matchedFragment;

    private Component denialMessage;
    private boolean notifyPlayer;
    private boolean triggerAlerts;
    private boolean recordIncident;
    private boolean cancelled;

    public LegendChatBlockedEvent(boolean async,
                                  UUID senderId,
                                  String senderName,
                                  String plainMessage,
                                  ModerationContext context,
                                  ModerationReason reason,
                                  String matchedFragment,
                                  Component denialMessage,
                                  boolean notifyPlayer,
                                  boolean triggerAlerts,
                                  boolean recordIncident) {
        super(async);
        this.senderId = Objects.requireNonNull(senderId, "senderId");
        this.senderName = Objects.requireNonNull(senderName, "senderName");
        this.plainMessage = Objects.requireNonNull(plainMessage, "plainMessage");
        this.context = Objects.requireNonNull(context, "context");
        this.reason = Objects.requireNonNull(reason, "reason");
        this.matchedFragment = matchedFragment;
        this.denialMessage = denialMessage;
        this.notifyPlayer = notifyPlayer;
        this.triggerAlerts = triggerAlerts;
        this.recordIncident = recordIncident;
    }

    public UUID senderId() {
        return senderId;
    }

    public String senderName() {
        return senderName;
    }

    public String plainMessage() {
        return plainMessage;
    }

    public ModerationContext context() {
        return context;
    }

    public ModerationReason reason() {
        return reason;
    }

    public String matchedFragment() {
        return matchedFragment;
    }

    public Component denialMessage() {
        return denialMessage;
    }

    public void setDenialMessage(Component denialMessage) {
        this.denialMessage = denialMessage;
    }

    public boolean shouldNotifyPlayer() {
        return notifyPlayer;
    }

    public void setNotifyPlayer(boolean notifyPlayer) {
        this.notifyPlayer = notifyPlayer;
    }

    public boolean shouldTriggerAlerts() {
        return triggerAlerts;
    }

    public void setTriggerAlerts(boolean triggerAlerts) {
        this.triggerAlerts = triggerAlerts;
    }

    public boolean shouldRecordIncident() {
        return recordIncident;
    }

    public void setRecordIncident(boolean recordIncident) {
        this.recordIncident = recordIncident;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
