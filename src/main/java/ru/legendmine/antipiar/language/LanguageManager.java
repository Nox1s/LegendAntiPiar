package ru.legendmine.antipiar.language;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

/** Загружает MiniMessage-шаблоны при старте/перезагрузке и публикует immutable-компоненты. */
public final class LanguageManager {

    private static final String RESOURCE_NAME = "lang.yml";
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY_AMPERSAND = LegacyComponentSerializer.legacyAmpersand();
    private static final List<String> DEFAULT_PATHS = List.of(
            "prefix",
            "chat.blocked-link", "chat.blocked-obfuscated-address", "chat.blocked-ip",
            "chat.blocked-invitation", "chat.blocked-phrase", "chat.blocked-repeated-invitation",
            "chat.new-player-delay",
            "censor.enabled", "censor.disabled", "censor.disabled-by-server", "censor.player-only",
            "alerts.in-game",
            "admin.no-permission", "admin.usage", "admin.reloaded", "admin.refreshed",
            "admin.unknown-subcommand", "admin.alerts-enabled", "admin.alerts-disabled", "admin.alerts-player-only",
            "admin.stats-header", "admin.stats-checked",
            "admin.stats-blocked", "admin.stats-average", "admin.stats-maximum",
            "admin.stats-p50", "admin.stats-p95", "admin.stats-p99",
            "admin.stats-incident-queue", "admin.stats-history-queue", "admin.stats-dropped"
    );
    private static final Map<String, String> LEGACY_DEFAULTS = Map.ofEntries(
            Map.entry("prefix", "&8[&dLegendAntiPiar&8] &r"),
            Map.entry("chat.blocked-link", "&cСообщения со ссылками запрещены."),
            Map.entry("chat.blocked-ip", "&cОтправка IP-адресов в чат запрещена."),
            Map.entry("chat.new-player-delay", "&eВы недавно зашли на сервер. Возможность писать в чат скоро появится."),
            Map.entry("admin.no-permission", "&cНедостаточно прав."),
            Map.entry("admin.usage", "&7Использование: &f/lap <reload|refresh|stats>"),
            Map.entry("admin.reloaded", "&aКонфигурация и сообщения перезагружены."),
            Map.entry("admin.refreshed", "&aКэш разрешений игроков обновлён."),
            Map.entry("admin.unknown-subcommand", "&cНеизвестная подкоманда. Используйте &f/lap&c."),
            Map.entry("admin.stats-header", "&7Статистика LegendAntiPiar:"),
            Map.entry("admin.stats-checked", "&7Проверено сообщений: &f%checked%"),
            Map.entry("admin.stats-blocked", "&7Заблокировано: &f%blocked%"),
            Map.entry("admin.stats-average", "&7Среднее время Fast Path: &f%average% мс"),
            Map.entry("admin.stats-maximum", "&7Максимальное время Fast Path: &f%maximum% мс"),
            Map.entry("admin.stats-incident-queue", "&7Очередь инцидентов: &f%incident_queue%"),
            Map.entry("admin.stats-history-queue", "&7Очередь истории: &f%history_queue%"),
            Map.entry("admin.stats-dropped", "&7Потеряно фоновых записей: &f%dropped%")
    );

    private final JavaPlugin plugin;
    private final AtomicReference<LanguageSnapshot> current = new AtomicReference<>(
            new LanguageSnapshot(Component.empty(), Map.of(), Map.of())
    );

    public LanguageManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), RESOURCE_NAME);
        if (!file.exists()) {
            plugin.saveResource(RESOURCE_NAME, false);
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        mergeDefaultLanguage(file, yaml);
        Component prefix = deserialize(yaml.getString("prefix",
                "<dark_gray>⟦</dark_gray><gradient:#A78BFA:#22D3EE><bold>LEGEND</bold></gradient>"
                        + "<dark_gray> / </dark_gray><white>ЗАЩИТА ЧАТА</white><dark_gray>⟧ </dark_gray>"));
        Map<String, String> templates = new LinkedHashMap<>();
        add(templates, yaml, "chat.blocked-link", defaultMessage("Ссылка или внешний адрес запрещены."));
        add(templates, yaml, "chat.blocked-obfuscated-address",
                defaultMessage("Обнаружен адрес, замаскированный пробелами или похожими символами."));
        add(templates, yaml, "chat.blocked-ip", defaultMessage("IP-адреса запрещены."));
        add(templates, yaml, "chat.blocked-invitation", defaultMessage("Рекламные приглашения на другие серверы запрещены."));
        add(templates, yaml, "chat.blocked-phrase", defaultMessage("Фраза находится в локальном блок-листе."));
        add(templates, yaml, "chat.blocked-repeated-invitation", defaultMessage("Слишком много приглашений подряд."));
        add(templates, yaml, "chat.new-player-delay", defaultMessage("Чат временно недоступен для нового игрока."));
        add(templates, yaml, "censor.enabled",
                "<dark_gray>╭─</dark_gray> <gradient:#A78BFA:#22D3EE><bold>ЗАЩИТА LEGEND</bold></gradient> <dark_gray>·</dark_gray> <#34D399><bold>ЦЕНЗУРА ВКЛЮЧЕНА</bold></#34D399>\n"
                        + "<dark_gray>╰─</dark_gray> <gray>Нецензурная лексика скрывается только для вас.</gray> <dark_gray>✦</dark_gray>");
        add(templates, yaml, "censor.disabled",
                "<dark_gray>╭─</dark_gray> <gradient:#A78BFA:#22D3EE><bold>ЗАЩИТА LEGEND</bold></gradient> <dark_gray>·</dark_gray> <#FBBF24><bold>ЦЕНЗУРА ВЫКЛЮЧЕНА</bold></#FBBF24>\n"
                        + "<dark_gray>╰─</dark_gray> <gray>Сообщения снова отображаются без маскировки.</gray> <dark_gray>✦</dark_gray>");
        add(templates, yaml, "censor.disabled-by-server", "<#FB7185>✕ Персональная цензура отключена администрацией сервера.</#FB7185>");
        add(templates, yaml, "censor.player-only", "<#FB7185>✕ Эту команду может использовать только игрок.</#FB7185>");
        add(templates, yaml, "alerts.in-game",
                "<dark_gray>╭─</dark_gray> <gradient:#A78BFA:#22D3EE><bold>LEGEND</bold></gradient> <dark_gray>·</dark_gray> <#FB7185><bold>РИСК ПИАРА</bold></#FB7185> <dark_gray>[</dark_gray><white><channel></white><dark_gray>]</dark_gray>\n"
                        + "<dark_gray>│</dark_gray> <gray>Игрок:</gray> <white><bold><player></bold></white> <dark_gray>·</dark_gray> <gray>Причина:</gray> <#FBBF24><reason></#FBBF24>\n"
                        + "<dark_gray>│</dark_gray> <gray>Текст:</gray> <hover:show_text:'<gray>Полное сообщение:</gray><newline><white><full_message></white>'><#E2E8F0><sample></#E2E8F0></hover>\n"
                        + "<dark_gray>╰─</dark_gray> <click:suggest_command:'/mute <player> 30m Реклама / Пиар'><#22D3EE>[Наказать]</#22D3EE></click> <dark_gray>·</dark_gray> <click:run_command:'/tp <player>'><#A78BFA>[Телепорт]</#A78BFA></click>");
        add(templates, yaml, "admin.no-permission", "<#FB7185>✕ У вас недостаточно прав для этой команды.</#FB7185>");
        add(templates, yaml, "admin.usage", "<gradient:#A78BFA:#22D3EE><bold>ЗАЩИТА LEGEND</bold></gradient> <dark_gray>›</dark_gray> <white>/lap <aqua>reload</aqua><dark_gray> · </dark_gray><aqua>refresh</aqua><dark_gray> · </dark_gray><aqua>stats</aqua><dark_gray> · </dark_gray><aqua>alerts</aqua></white>");
        add(templates, yaml, "admin.reloaded", "<gradient:#34D399:#22D3EE><bold>✓ ПРАВИЛА ПЕРЕЗАГРУЖЕНЫ</bold></gradient> <dark_gray>·</dark_gray> <gray>Настройки, словари и оформление перезагружены.</gray>");
        add(templates, yaml, "admin.refreshed", "<gradient:#34D399:#22D3EE><bold>✓ КЭШ ИГРОКОВ ОБНОВЛЁН</bold></gradient> <dark_gray>·</dark_gray> <gray>Кэш прав игроков обновлён.</gray>");
        add(templates, yaml, "admin.unknown-subcommand", "<#FB7185>✕ Неизвестная подкоманда. Используйте <white>/lap</white>.</#FB7185>");
        add(templates, yaml, "admin.alerts-enabled", "<gradient:#34D399:#22D3EE><bold>✓ ОПОВЕЩЕНИЯ ВКЛЮЧЕНЫ</bold></gradient> <dark_gray>·</dark_gray> <gray>Вы снова получаете уведомления о риске пиара.</gray>");
        add(templates, yaml, "admin.alerts-disabled", "<#FBBF24><bold>⏸ ОПОВЕЩЕНИЯ ОТКЛЮЧЕНЫ</bold></#FBBF24> <dark_gray>·</dark_gray> <gray>Уведомления о риске пиара временно скрыты для вас.</gray>");
        add(templates, yaml, "admin.alerts-player-only", "<#FB7185>✕ Переключать персональные оповещения может только игрок.</#FB7185>");
        add(templates, yaml, "admin.stats-header", "<dark_gray>╭─</dark_gray> <gradient:#A78BFA:#22D3EE><bold>ЗАЩИТА LEGEND</bold></gradient> <dark_gray>·</dark_gray> <white>МОНИТОРИНГ</white>");
        add(templates, yaml, "admin.stats-checked", "<dark_gray>│</dark_gray> <gray>Проверено сообщений</gray> <white>%checked%</white>");
        add(templates, yaml, "admin.stats-blocked", "<dark_gray>│</dark_gray> <gray>Заблокировано сообщений</gray> <#FB7185>%blocked%</#FB7185>");
        add(templates, yaml, "admin.stats-average", "<dark_gray>│</dark_gray> <gray>Быстрая проверка · среднее</gray> <#22D3EE>%average% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-maximum", "<dark_gray>│</dark_gray> <gray>Быстрая проверка · максимум</gray> <white>%maximum% мс</white>");
        add(templates, yaml, "admin.stats-p50", "<dark_gray>│</dark_gray> <gray>Задержка · p50</gray> <#22D3EE>%p50% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-p95", "<dark_gray>│</dark_gray> <gray>Задержка · p95</gray> <#22D3EE>%p95% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-p99", "<dark_gray>│</dark_gray> <gray>Задержка · p99</gray> <#22D3EE>%p99% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-incident-queue", "<dark_gray>│</dark_gray> <gray>Очередь инцидентов</gray> <white>%incident_queue%</white>");
        add(templates, yaml, "admin.stats-history-queue", "<dark_gray>│</dark_gray> <gray>Очередь истории</gray> <white>%history_queue%</white>");
        add(templates, yaml, "admin.stats-dropped", "<dark_gray>╰─</dark_gray> <gray>Пропущено фоновых записей</gray> <#FBBF24>%dropped%</#FBBF24>");

        Map<String, Component> components = new LinkedHashMap<>();
        templates.forEach((key, template) -> components.put(key, deserialize(template)));
        current.set(new LanguageSnapshot(prefix, Map.copyOf(components), Map.copyOf(templates)));
    }

    /** Компоненты уже разобраны заранее; этот метод безопасно вызывать из async chat-thread. */
    public Component get(String key) {
        LanguageSnapshot snapshot = current.get();
        Component message = snapshot.components().getOrDefault(key, Component.text(key));
        return shouldOmitPrefix(key) ? message : snapshot.prefix().append(message);
    }

    public Component getReplacing(String key, Map<String, String> replacements) {
        LanguageSnapshot snapshot = current.get();
        Component message = snapshot.components().getOrDefault(key, Component.text(key));
        for (Map.Entry<String, String> replacement : replacements.entrySet()) {
            message = message.replaceText(net.kyori.adventure.text.TextReplacementConfig.builder()
                    .matchLiteral("%" + replacement.getKey() + "%")
                    .replacement(Component.text(replacement.getValue() == null ? "" : replacement.getValue()))
                    .build());
        }
        return shouldOmitPrefix(key) ? message : snapshot.prefix().append(message);
    }

    /** Безопасный рендер MiniMessage-шаблона с Placeholder.unparsed (включая HoverEvent и ClickEvent). */
    public Component renderTemplate(String key, Map<String, String> placeholders) {
        LanguageSnapshot snapshot = current.get();
        String template = snapshot.templates().get(key);
        if (template == null) {
            return Component.text(key);
        }
        TagResolver.Builder resolver = TagResolver.builder();
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String value = entry.getValue() == null ? "" : entry.getValue();
            resolver.resolver(Placeholder.unparsed(entry.getKey(), value));
        }
        try {
            return MINI_MESSAGE.deserialize(template, resolver.build());
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Не удалось разобрать шаблон MiniMessage: " + key, exception);
            return Component.text(template);
        }
    }

    private static boolean shouldOmitPrefix(String key) {
        return key.startsWith("chat.")
                || key.startsWith("alerts.")
                || key.startsWith("admin.stats-")
                || key.equals("censor.enabled")
                || key.equals("censor.disabled");
    }

    /** Добавляет новые ключи и обновляет только неизменённые встроенные тексты предыдущей версии. */
    private void mergeDefaultLanguage(File file, YamlConfiguration target) {
        try (InputStream resource = plugin.getResource(RESOURCE_NAME)) {
            if (resource == null) {
                return;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(resource, StandardCharsets.UTF_8)
            );
            boolean changed = false;
            for (String path : DEFAULT_PATHS) {
                String defaultValue = defaults.getString(path, null);
                if (defaultValue == null) {
                    continue;
                }
                String currentValue = target.getString(path, null);
                boolean missing = currentValue == null;
                boolean unchangedLegacyDefault = Objects.equals(currentValue, LEGACY_DEFAULTS.get(path));
                if ((missing || unchangedLegacyDefault) && !Objects.equals(currentValue, defaultValue)) {
                    target.set(path, defaultValue);
                    changed = true;
                }
            }
            if (changed) {
                target.save(file);
                plugin.getLogger().info("lang.yml обновлён: добавлены новые сообщения и оформление по умолчанию.");
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("Не удалось обновить lang.yml: " + exception.getMessage());
        }
    }

    private static void add(Map<String, String> templates,
                            YamlConfiguration yaml,
                            String key,
                            String fallback) {
        String configured = yaml.getString(key, fallback);
        templates.put(key, configured == null ? fallback : configured);
    }

    private Component deserialize(String value) {
        if (value == null) {
            return Component.empty();
        }
        try {
            return containsLegacyFormatting(value)
                    ? LEGACY_AMPERSAND.deserialize(value)
                    : MINI_MESSAGE.deserialize(value);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Не удалось разобрать MiniMessage в lang.yml: " + value, exception);
            return Component.text(value);
        }
    }

    private boolean containsLegacyFormatting(String value) {
        if (value.indexOf('<') >= 0) {
            return false;
        }
        for (int i = 0; i + 1 < value.length(); i++) {
            if (value.charAt(i) == '&' && "0123456789abcdefklmnorx".indexOf(
                    Character.toLowerCase(value.charAt(i + 1))) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static String defaultMessage(String detail) {
        return "<dark_gray>╭─</dark_gray> <gradient:#A78BFA:#22D3EE><bold>ЗАЩИТА LEGEND</bold></gradient> "
                + "<dark_gray>·</dark_gray> <#FB7185><bold>СООБЩЕНИЕ ПЕРЕХВАЧЕНО</bold></#FB7185>\n"
                + "<dark_gray>│</dark_gray> <white>" + detail + "</white>\n"
                + "<dark_gray>╰─</dark_gray> <gray>Сообщение не было опубликовано.</gray> <dark_gray>✦</dark_gray>";
    }

    private record LanguageSnapshot(
            Component prefix,
            Map<String, Component> components,
            Map<String, String> templates
    ) {
    }
}
