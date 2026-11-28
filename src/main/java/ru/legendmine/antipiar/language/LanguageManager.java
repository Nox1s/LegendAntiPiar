package ru.legendmine.antipiar.language;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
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
            "admin.no-permission", "admin.usage", "admin.reloaded", "admin.refreshed",
            "admin.unknown-subcommand", "admin.stats-header", "admin.stats-checked",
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
            new LanguageSnapshot(Component.empty(), Map.of())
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
                "<green>✓ Персональная цензура включена.</green> <gray>Маты и оскорбления скрываются только у вас.</gray>");
        add(templates, yaml, "censor.disabled",
                "<yellow>Персональная цензура выключена.</yellow> <gray>Сообщения снова отображаются без изменений.</gray>");
        add(templates, yaml, "censor.disabled-by-server", "<red>Персональная цензура отключена администрацией сервера.</red>");
        add(templates, yaml, "censor.player-only", "<red>Эту команду может использовать только игрок.</red>");
        add(templates, yaml, "admin.no-permission", "<red>У вас недостаточно прав для этой команды.</red>");
        add(templates, yaml, "admin.usage", "<gray>Использование:</gray> <white>/lap <reset><aqua>reload</aqua><gray>|</gray><aqua>refresh</aqua><gray>|</gray><aqua>stats</aqua></white>");
        add(templates, yaml, "admin.reloaded", "<green>✓ Конфигурация и язык успешно перезагружены.</green>");
        add(templates, yaml, "admin.refreshed", "<green>✓ Кэш игроков обновлён.</green>");
        add(templates, yaml, "admin.unknown-subcommand", "<red>Неизвестная подкоманда. Используйте <white>/lap</white>.</red>");
        add(templates, yaml, "admin.stats-header", "<gradient:#A78BFA:#22D3EE><bold>ЗАЩИТА LEGEND</bold></gradient> <dark_gray>•</dark_gray> <white>СТАТИСТИКА</white>");
        add(templates, yaml, "admin.stats-checked", "<dark_gray>▸</dark_gray> <gray>Проверено:</gray> <white>%checked%</white>");
        add(templates, yaml, "admin.stats-blocked", "<dark_gray>▸</dark_gray> <gray>Заблокировано:</gray> <#FB7185>%blocked%</#FB7185>");
        add(templates, yaml, "admin.stats-average", "<dark_gray>▸</dark_gray> <gray>Среднее время обработки:</gray> <#22D3EE>%average% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-maximum", "<dark_gray>▸</dark_gray> <gray>Максимальное время:</gray> <white>%maximum% мс</white>");
        add(templates, yaml, "admin.stats-p50", "<dark_gray>▸</dark_gray> <gray>p50:</gray> <#22D3EE>%p50% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-p95", "<dark_gray>▸</dark_gray> <gray>p95:</gray> <#22D3EE>%p95% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-p99", "<dark_gray>▸</dark_gray> <gray>p99:</gray> <#22D3EE>%p99% мс</#22D3EE>");
        add(templates, yaml, "admin.stats-incident-queue", "<dark_gray>▸</dark_gray> <gray>Очередь инцидентов:</gray> <white>%incident_queue%</white>");
        add(templates, yaml, "admin.stats-history-queue", "<dark_gray>▸</dark_gray> <gray>Очередь истории:</gray> <white>%history_queue%</white>");
        add(templates, yaml, "admin.stats-dropped", "<dark_gray>▸</dark_gray> <gray>Потеряно фоновых записей:</gray> <#FBBF24>%dropped%</#FBBF24>");

        Map<String, Component> components = new LinkedHashMap<>();
        templates.forEach((key, template) -> components.put(key, deserialize(template)));
        current.set(new LanguageSnapshot(prefix, Map.copyOf(components)));
    }

    /** Компоненты уже разобраны заранее; этот метод безопасно вызывать из async chat-thread. */
    public Component get(String key) {
        LanguageSnapshot snapshot = current.get();
        Component message = snapshot.components().getOrDefault(key, Component.text(key));
        return key.startsWith("chat.") || key.startsWith("admin.stats-")
                ? message : snapshot.prefix().append(message);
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
        return key.startsWith("chat.") || key.startsWith("admin.stats-")
                ? message : snapshot.prefix().append(message);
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
            Map<String, Component> components
    ) {
    }
}
