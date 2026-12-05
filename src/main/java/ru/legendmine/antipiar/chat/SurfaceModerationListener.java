package ru.legendmine.antipiar.chat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.inventory.meta.BookMeta;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.ModerationContext;
import ru.legendmine.antipiar.api.ModerationResult;
import ru.legendmine.antipiar.config.PluginSettings;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Проверяет текст на табличках и в книгах, пресекая обход фильтра чата через игровые предметы. */
public final class SurfaceModerationListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN_TEXT = PlainTextComponentSerializer.plainText();

    private final AtomicReference<PluginSettings> settings;
    private final ChatModerationService moderationService;

    public SurfaceModerationListener(AtomicReference<PluginSettings> settings,
                                     ChatModerationService moderationService) {
        this.settings = settings;
        this.moderationService = moderationService;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (!settings.get().filterSigns()) {
            return;
        }
        List<Component> lines = event.lines();
        StringBuilder combined = new StringBuilder();
        for (Component line : lines) {
            if (line == null) {
                continue;
            }
            String plain = PLAIN_TEXT.serialize(line).trim();
            if (!plain.isEmpty()) {
                if (!combined.isEmpty()) {
                    combined.append(' ');
                }
                combined.append(plain);
            }
        }
        if (combined.isEmpty()) {
            return;
        }

        Player player = event.getPlayer();
        ModerationResult result = moderationService.moderate(
                player.getUniqueId(),
                player.getName(),
                combined.toString(),
                ModerationContext.sign()
        );
        if (!result.allowed()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBookEdit(PlayerEditBookEvent event) {
        if (!settings.get().filterBooks()) {
            return;
        }
        BookMeta meta = event.getNewBookMeta();
        StringBuilder combined = new StringBuilder();
        if (meta.hasTitle() && meta.getTitle() != null && !meta.getTitle().isBlank()) {
            combined.append(meta.getTitle().trim());
        }
        for (Component page : meta.pages()) {
            if (page == null) {
                continue;
            }
            String plain = PLAIN_TEXT.serialize(page).trim();
            if (!plain.isEmpty()) {
                if (!combined.isEmpty()) {
                    combined.append(' ');
                }
                combined.append(plain);
                if (combined.length() >= 4_096) {
                    break;
                }
            }
        }
        if (combined.isEmpty()) {
            return;
        }

        Player player = event.getPlayer();
        ModerationResult result = moderationService.moderate(
                player.getUniqueId(),
                player.getName(),
                combined.toString(),
                ModerationContext.book()
        );
        if (!result.allowed()) {
            event.setCancelled(true);
        }
    }
}
