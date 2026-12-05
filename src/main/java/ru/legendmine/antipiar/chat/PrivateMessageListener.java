package ru.legendmine.antipiar.chat;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.ModerationResult;
import ru.legendmine.antipiar.chat.PrivateMessageParser.ExtractedCommandMessage;
import ru.legendmine.antipiar.config.PluginSettings;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Двухфазный перехватчик команд ЛС и канального чата (LOWEST + HIGHEST).
 * Срабатывает ДО того, как Essentials, CMI, Chatty, Flectone или клановые плагины
 * перехватят команду в своём PlayerCommandPreprocessEvent.
 */
public final class PrivateMessageListener implements Listener {

    private final AtomicReference<PluginSettings> settings;
    private final ChatModerationService moderationService;
    private final Set<PlayerCommandPreprocessEvent> blockedEvents =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    public PrivateMessageListener(AtomicReference<PluginSettings> settings,
                                  ChatModerationService moderationService) {
        this.settings = settings;
        this.moderationService = moderationService;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onCommandLowest(PlayerCommandPreprocessEvent event) {
        PluginSettings current = settings.get();
        if (!current.privateMessageFilterEnabled()) {
            return;
        }

        ExtractedCommandMessage extracted = PrivateMessageParser.extractCommand(
                event.getMessage(),
                current.privateMessageCommandsWithTarget(),
                current.privateMessageCommandsWithoutTarget(),
                current.chatCommands()
        );
        if (extracted == null) {
            return;
        }

        Player player = event.getPlayer();
        ModerationResult result = moderationService.moderate(
                player.getUniqueId(),
                player.getName(),
                extracted.message(),
                extracted.context()
        );
        if (!result.allowed()) {
            if (blockedEvents.size() > 512) {
                blockedEvents.clear();
            }
            blockedEvents.add(event);
            applyCommandBlock(event, current);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onCommandHighest(PlayerCommandPreprocessEvent event) {
        if (blockedEvents.remove(event)) {
            applyCommandBlock(event, settings.get());
        }
    }

    private static void applyCommandBlock(PlayerCommandPreprocessEvent event, PluginSettings current) {
        event.setCancelled(true);
        if (current.hardChatIntercept()) {
            event.setMessage("/");
        }
    }
}
