package ru.legendmine.antipiar.chat;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerChatEvent;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.ModerationContext;
import ru.legendmine.antipiar.api.ModerationResult;
import ru.legendmine.antipiar.config.PluginSettings;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Двухслойный перехватчик чата (LOWEST + HIGHEST), работающий поверх любых чат-плагинов:
 * 1) Перехватывает событие самым первым (LOWEST + loadbefore).
 * 2) При блокировке очищает получателей и сообщение (hard-intercept), чтобы плагины,
 *    забывшие проверить isCancelled() или вызывающие setCancelled(false), не разослали рекламу.
 * 3) На HIGHEST повторно гарантирует блокировку либо оборачивает финальный ChatRenderer с кэшированием цензуры.
 */
public final class ChatListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN_TEXT = PlainTextComponentSerializer.plainText();

    private final ChatModerationService moderationService;
    private final AtomicReference<PluginSettings> settings;
    private final Set<Event> blockedEvents = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public ChatListener(ChatModerationService moderationService,
                        AtomicReference<PluginSettings> settings) {
        this.moderationService = moderationService;
        this.settings = settings;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onPaperChatLowest(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        ModerationResult result = moderationService.moderate(
                sender.getUniqueId(),
                sender.getName(),
                PLAIN_TEXT.serialize(event.message()),
                ModerationContext.publicChat()
        );
        if (!result.allowed()) {
            trackBlocked(event);
            applyPaperBlock(event);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPaperChatHighest(AsyncChatEvent event) {
        if (blockedEvents.remove(event)) {
            applyPaperBlock(event);
            return;
        }
        if (event.isCancelled()) {
            return;
        }

        ChatRenderer originalRenderer = event.renderer();
        AtomicReference<Component> cachedSource = new AtomicReference<>();
        AtomicReference<Component> cachedCensored = new AtomicReference<>();

        event.renderer((source, sourceDisplayName, message, viewer) -> {
            Component visibleMessage = message;
            if (viewer instanceof Player receivingPlayer
                    && moderationService.isCensorshipEnabled(receivingPlayer.getUniqueId())) {
                if (cachedSource.get() == message && cachedCensored.get() != null) {
                    visibleMessage = cachedCensored.get();
                } else {
                    Component computed = moderationService.censorComponent(message);
                    cachedSource.set(message);
                    cachedCensored.set(computed);
                    visibleMessage = computed;
                }
            }
            return originalRenderer.render(source, sourceDisplayName, visibleMessage, viewer);
        });
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onLegacyAsyncChatLowest(AsyncPlayerChatEvent event) {
        Player sender = event.getPlayer();
        ModerationResult result = moderationService.moderate(
                sender.getUniqueId(),
                sender.getName(),
                event.getMessage(),
                ModerationContext.publicChat()
        );
        if (!result.allowed()) {
            trackBlocked(event);
            applyLegacyAsyncBlock(event);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLegacyAsyncChatHighest(AsyncPlayerChatEvent event) {
        if (blockedEvents.remove(event)) {
            applyLegacyAsyncBlock(event);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onLegacySyncChatLowest(PlayerChatEvent event) {
        Player sender = event.getPlayer();
        ModerationResult result = moderationService.moderate(
                sender.getUniqueId(),
                sender.getName(),
                event.getMessage(),
                ModerationContext.publicChat()
        );
        if (!result.allowed()) {
            trackBlocked(event);
            applyLegacySyncBlock(event);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onLegacySyncChatHighest(PlayerChatEvent event) {
        if (blockedEvents.remove(event)) {
            applyLegacySyncBlock(event);
        }
    }

    private void applyPaperBlock(AsyncChatEvent event) {
        event.setCancelled(true);
        if (settings.get().hardChatIntercept()) {
            clearAudienceSetSafely(event.viewers());
            event.message(Component.empty());
            event.renderer((source, sourceDisplayName, message, viewer) -> Component.empty());
        }
    }

    @SuppressWarnings("deprecation")
    private void applyLegacyAsyncBlock(AsyncPlayerChatEvent event) {
        event.setCancelled(true);
        if (settings.get().hardChatIntercept()) {
            clearSetSafely(event.getRecipients());
            event.setMessage("");
        }
    }

    @SuppressWarnings("deprecation")
    private void applyLegacySyncBlock(PlayerChatEvent event) {
        event.setCancelled(true);
        if (settings.get().hardChatIntercept()) {
            clearSetSafely(event.getRecipients());
            event.setMessage("");
        }
    }

    private void trackBlocked(Event event) {
        if (blockedEvents.size() > 512) {
            blockedEvents.clear();
        }
        blockedEvents.add(event);
    }

    private static void clearAudienceSetSafely(Set<Audience> viewers) {
        try {
            viewers.clear();
        } catch (UnsupportedOperationException ignored) {
            // Некоторые реализации Paper возвращают unmodifiable view для ленивых зрителей.
        }
    }

    private static void clearSetSafely(Set<?> set) {
        try {
            set.clear();
        } catch (UnsupportedOperationException ignored) {
            // Защита от неизменяемых коллекций сторонних плагинов.
        }
    }
}
