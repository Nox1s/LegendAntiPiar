package ru.legendmine.antipiar.chat;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.ModerationResult;

/**
 * Мост стандартных Bukkit/Paper событий:
 * сначала проверяет сообщение, затем оставляет остальным плагинам то же самое событие.
 */
public final class ChatListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN_TEXT = PlainTextComponentSerializer.plainText();

    private final ChatModerationService moderationService;

    public ChatListener(ChatModerationService moderationService) {
        this.moderationService = moderationService;
    }

    /**
     * LOWEST нужен, чтобы чат-плагины, читающие AsyncChatEvent, получали уже проверенное сообщение.
     * ignoreCancelled=false также позволяет защитить событие, предварительно отменённое другим listener.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onPaperChat(AsyncChatEvent event) {
        ModerationResult result = moderationService.moderate(
                event.getPlayer().getUniqueId(),
                null,
                PLAIN_TEXT.serialize(event.message())
        );
        if (!result.allowed()) {
            event.setCancelled(true);
        }
    }

    /**
     * Персональная цензура применяется после типичных форматтеров чата,
     * оборачивая их renderer, а не заменяя его.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPaperChatRender(AsyncChatEvent event) {
        ChatRenderer originalRenderer = event.renderer();
        event.renderer((source, sourceDisplayName, message, viewer) -> {
            Component visibleMessage = viewer instanceof Player receivingPlayer
                    ? moderationService.censorFor(receivingPlayer.getUniqueId(), message)
                    : message;
            return originalRenderer.render(source, sourceDisplayName, visibleMessage, viewer);
        });
    }

    /**
     * Fallback для чат-плагинов на старом Bukkit AsyncPlayerChatEvent.
     * Старое API не умеет per-viewer renderer, поэтому /cenzyr здесь не может
     * быть применён отдельно каждому получателю без ломки форматтера чата.
     */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onLegacyChat(AsyncPlayerChatEvent event) {
        ModerationResult result = moderationService.moderate(
                event.getPlayer().getUniqueId(), null, event.getMessage()
        );
        if (!result.allowed()) {
            event.setCancelled(true);
        }
    }
}
