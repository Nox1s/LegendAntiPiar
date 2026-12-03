package ru.legendmine.antipiar.chat;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import ru.legendmine.antipiar.api.ModerationResult;
import ru.legendmine.antipiar.api.internal.DefaultChatModerationService;
import ru.legendmine.antipiar.config.PluginSettings;

import java.util.concurrent.atomic.AtomicReference;

/** Проверяет текст популярных команд личных сообщений до передачи команды обработчику. */
public final class PrivateMessageListener implements Listener {

    private final AtomicReference<PluginSettings> settings;
    private final DefaultChatModerationService moderationService;

    public PrivateMessageListener(AtomicReference<PluginSettings> settings,
                                  DefaultChatModerationService moderationService) {
        this.settings = settings;
        this.moderationService = moderationService;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrivateMessageCommand(PlayerCommandPreprocessEvent event) {
        PluginSettings current = settings.get();
        if (!current.privateMessageFilterEnabled()) {
            return;
        }

        String rawMessage = PrivateMessageParser.extractMessage(
                event.getMessage(),
                current.privateMessageCommandsWithTarget(),
                current.privateMessageCommandsWithoutTarget()
        );
        if (rawMessage == null || rawMessage.isBlank()) {
            return;
        }

        Player player = event.getPlayer();
        ModerationResult result = moderationService.moderatePrivateMessage(
                player.getUniqueId(), player.getName(), rawMessage
        );
        if (!result.allowed()) {
            event.setCancelled(true);
        }
    }
}
