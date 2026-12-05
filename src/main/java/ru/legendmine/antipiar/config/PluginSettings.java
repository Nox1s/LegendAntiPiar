package ru.legendmine.antipiar.config;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;

import java.net.IDN;
import java.net.URI;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Неизменяемый снимок настроек, безопасный для чтения из chat-thread. */
public record PluginSettings(
        long newPlayerDelayMillis,
        boolean hardChatIntercept,
        String bypassPermission,
        String bypassDelayPermission,
        String alertsPermission,
        boolean blockIpAddresses,
        boolean blockLinks,
        boolean blockAdvertisementInvitations,
        boolean blockRepeatedInvitations,
        boolean privateMessageFilterEnabled,
        Set<String> privateMessageCommandsWithTarget,
        Set<String> privateMessageCommandsWithoutTarget,
        Set<String> chatCommands,
        boolean filterSigns,
        boolean filterBooks,
        boolean censorEnabled,
        String censorReplacement,
        Set<String> censorWords,
        int repeatedInvitationThreshold,
        long repeatedInvitationWindowMillis,
        Set<String> allowedHosts,
        Set<String> invitationTerms,
        Set<String> serverContextTerms,
        Set<String> blockedPhrases,
        long alertCooldownMillis,
        boolean ignoreNewPlayerDelayAlerts,
        boolean inGameAlertEnabled,
        Sound inGameAlertSound,
        boolean discordAlertEnabled,
        URI discordWebhookUri,
        String discordUsername,
        String discordAvatarUrl,
        int discordTimeoutMillis,
        DiscordProxySettings discordProxy,
        boolean saveMessageHistory,
        boolean saveIncidentSamples,
        int retentionDays
) {

    public record DiscordProxySettings(
            boolean enabled,
            ProxyType type,
            String host,
            int port,
            String username,
            String password
    ) {
        public static final DiscordProxySettings DISABLED =
                new DiscordProxySettings(false, ProxyType.HTTP, "", 0, "", "");

        public DiscordProxySettings {
            type = type == null ? ProxyType.HTTP : type;
            host = host == null ? "" : host.trim();
            username = username == null ? "" : username.trim();
            password = password == null ? "" : password;
            if (host.isEmpty() || port < 1 || port > 65_535) {
                enabled = false;
            }
        }

        public boolean hasCredentials() {
            return !username.isEmpty();
        }

        public enum ProxyType {
            HTTP,
            SOCKS
        }
    }

    private static final Set<String> DEFAULT_INVITATION_TERMS = Set.of(
            "заходи", "заходите", "заходи к нам", "заходите к нам", "забегай", "забегайте",
            "зайди", "залетай", "залетайте", "залетай к нам", "залетай на сервер", "залетайте на сервер",
            "заходи на сервер", "заходите на сервер", "го на сервер", "го играть", "го к нам", "пошли играть",
            "пошли на сервер", "приходи", "приходите", "приходи на сервер", "подключайся", "подключайтесь",
            "подключайся к серверу", "подключайтесь к серверу", "присоединяйся", "присоединяйтесь",
            "приглашаю", "приглашаем", "приглашаем на сервер", "играй у нас", "играйте у нас",
            "переходи на сервер", "переходите на сервер", "ищу игроков", "ждем игроков", "ждём игроков",
            "регистрируйся", "регистрируйтесь", "играй",
            "поиграй", "поиграйте", "переходи", "переходите", "вступай", "вступайте",
            "заглядывай", "загляните", "joinus", "join us", "join now", "join our", "join our server",
            "join the server", "join server", "join my server", "join my smp", "join this server",
            "play now", "play our", "play on", "play here", "playnow", "play with us", "play at",
            "go play", "go join", "come play", "come join", "come to our", "come to our server",
            "connect to server", "connect to my server", "connect to our", "enter the server",
            "enter our server", "visit our server", "visit us",
            "check out our server", "try our server", "looking for players", "recruiting players",
            "players wanted", "ищем игроков", "набираем игроков", "нужны игроки", "открыт набор"
    );
    private static final Set<String> DEFAULT_SERVER_CONTEXT_TERMS = Set.of(
            "сервер", "серв", "сервера", "серверу", "сервером", "сервере", "сервак", "серваке", "server", "servers",
            "minecraft", "майнкрафт", "minecraft server", "майн сервер", "сервер майнкрафт",
            "realm", "realms", "реалм", "пвп", "pvp", "ванилла", "vanilla", "mc", "анархия", "выживание", "грифер",
            "bedwars", "skywars", "skyblock", "survival", "anarchy", "factions", "prison",
            "smp", "проект", "project", "айпи", "ip", "address", "адрес", "launcher",
            "серверная сеть", "гильдия", "клан", "сеть серверов"
    );

    public PluginSettings {
        allowedHosts = Set.copyOf(allowedHosts);
        invitationTerms = Set.copyOf(invitationTerms);
        serverContextTerms = Set.copyOf(serverContextTerms);
        blockedPhrases = Set.copyOf(blockedPhrases);
        privateMessageCommandsWithTarget = Set.copyOf(privateMessageCommandsWithTarget);
        privateMessageCommandsWithoutTarget = Set.copyOf(privateMessageCommandsWithoutTarget);
        chatCommands = Set.copyOf(chatCommands);
        censorWords = Set.copyOf(censorWords);
        censorReplacement = censorReplacement == null || censorReplacement.isEmpty() ? "***" : censorReplacement;
        discordUsername = discordUsername == null ? "" : discordUsername.trim();
        discordAvatarUrl = discordAvatarUrl == null ? "" : discordAvatarUrl.trim();
        discordProxy = discordProxy == null ? DiscordProxySettings.DISABLED : discordProxy;
    }

    public static PluginSettings from(FileConfiguration config, FileConfiguration rules) {
        long delaySeconds = clamp(config.getLong("chat.new-player-delay-seconds", 30L), 0L, 3_600L);
        boolean hardIntercept = config.getBoolean("chat.hard-intercept", true);
        String bypassPermission = config.getString("chat.bypass-permission", "legendantipiar.bypass");
        String bypassDelayPermission = config.getString(
                "chat.bypass-delay-permission", "legendantipiar.bypass.delay"
        );
        String alertsPermission = config.getString("alerts.in-game.permission", "legendantipiar.alerts");

        Set<String> allowedHosts = new LinkedHashSet<>();
        for (String configuredHost : config.getStringList("detection.allowed-hosts")) {
            String host = normalizeConfiguredHost(configuredHost);
            if (!host.isEmpty()) {
                allowedHosts.add(host);
            }
        }

        Set<String> invitationTerms = readTerms(
                rules == null ? List.of() : rules.getStringList("invitation-terms"), DEFAULT_INVITATION_TERMS
        );
        Set<String> serverContextTerms = readTerms(
                rules == null ? List.of() : rules.getStringList("server-context-terms"), DEFAULT_SERVER_CONTEXT_TERMS
        );
        Set<String> blockedPhrases = readOptionalTerms(
                rules == null ? List.of() : rules.getStringList("blocked-phrases")
        );
        Set<String> censorWords = readOptionalTerms(
                rules == null ? List.of() : rules.getStringList("censor-words")
        );
        Set<String> privateMessageCommandsWithTarget = readCommandNames(
                config, "private-messages.commands-with-target",
                Set.of("msg", "tell", "w", "whisper", "m", "pm", "message", "t", "emsg", "etell", "ewhisper", "epm")
        );
        Set<String> privateMessageCommandsWithoutTarget = readCommandNames(
                config, "private-messages.commands-without-target",
                Set.of("r", "reply", "respond", "er", "ereply")
        );
        Set<String> chatCommands = readCommandNames(
                config, "private-messages.chat-commands",
                Set.of("me", "eme", "g", "global", "shout", "l", "local", "try", "do", "todo", "bc", "broadcast")
        );
        String censorReplacement = config.getString("censor.replacement", "***");
        long alertCooldownSeconds = clamp(config.getLong("alerts.cooldown-seconds", 3L), 0L, 300L);
        Sound alertSound = parseSound(config.getString("alerts.in-game.sound", "BLOCK_NOTE_BLOCK_BELL"));
        URI webhookUri = parseWebhookUri(config.getString("alerts.discord.webhook-url", ""));
        DiscordProxySettings discordProxy = readDiscordProxy(config);

        return new PluginSettings(
                delaySeconds * 1_000L,
                hardIntercept,
                validPermission(bypassPermission, "legendantipiar.bypass"),
                validPermission(bypassDelayPermission, "legendantipiar.bypass.delay"),
                validPermission(alertsPermission, "legendantipiar.alerts"),
                config.getBoolean("detection.block-ip-addresses", true),
                config.getBoolean("detection.block-links", true),
                config.getBoolean("detection.block-advertisement-invitations", true),
                config.getBoolean("detection.block-repeated-invitations", true),
                config.getBoolean("private-messages.enabled", true),
                privateMessageCommandsWithTarget,
                privateMessageCommandsWithoutTarget,
                chatCommands,
                config.getBoolean("surfaces.signs", true),
                config.getBoolean("surfaces.books", true),
                config.getBoolean("censor.enabled", true),
                censorReplacement == null ? "***" : censorReplacement,
                censorWords,
                (int) clamp(config.getLong("detection.repeated-invitation-threshold", 2L), 2L, 10L),
                clamp(config.getLong("detection.repeated-invitation-window-seconds", 15L), 2L, 300L) * 1_000L,
                allowedHosts,
                invitationTerms,
                serverContextTerms,
                blockedPhrases,
                alertCooldownSeconds * 1_000L,
                config.getBoolean("alerts.ignore-new-player-delay", true),
                config.getBoolean("alerts.in-game.enabled", true),
                alertSound,
                config.getBoolean("alerts.discord.enabled", false) && webhookUri != null,
                webhookUri,
                config.getString("alerts.discord.username", "LegendAntiPiar"),
                config.getString("alerts.discord.avatar-url", ""),
                (int) clamp(config.getLong("alerts.discord.timeout-millis", 5_000L), 1_000L, 10_000L),
                discordProxy,
                config.getBoolean("storage.save-message-history", false),
                config.getBoolean("storage.save-incident-samples", false),
                (int) clamp(config.getLong("storage.retention-days", 30L), 1L, 3_650L)
        );
    }

    private static DiscordProxySettings readDiscordProxy(FileConfiguration config) {
        boolean enabled = config.getBoolean("alerts.discord.proxy.enabled", false);
        if (!enabled) {
            return DiscordProxySettings.DISABLED;
        }
        String rawType = config.getString("alerts.discord.proxy.type", "HTTP");
        DiscordProxySettings.ProxyType type = rawType != null && rawType.trim().equalsIgnoreCase("SOCKS")
                ? DiscordProxySettings.ProxyType.SOCKS
                : DiscordProxySettings.ProxyType.HTTP;
        String host = config.getString("alerts.discord.proxy.host", "");
        int port = (int) clamp(config.getLong("alerts.discord.proxy.port", 8080L), 0L, 65_535L);
        String username = config.getString("alerts.discord.proxy.username", "");
        String password = config.getString("alerts.discord.proxy.password", "");
        return new DiscordProxySettings(true, type, host, port, username, password);
    }

    private static Sound parseSound(String rawSound) {
        if (rawSound == null || rawSound.isBlank()) {
            return null;
        }
        String trimmed = rawSound.trim();
        NamespacedKey directKey = NamespacedKey.fromString(trimmed.toLowerCase(Locale.ROOT));
        if (directKey != null) {
            Sound byKey = Registry.SOUNDS.get(directKey);
            if (byKey != null) {
                return byKey;
            }
        }
        String normalized = trimmed.toLowerCase(Locale.ROOT);
        for (Sound sound : Registry.SOUNDS) {
            NamespacedKey key = Registry.SOUNDS.getKey(sound);
            if (key != null && key.value().replace('.', '_').equals(normalized)) {
                return sound;
            }
        }
        return null;
    }

    private static URI parseWebhookUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http"))) {
                return null;
            }
            return uri.getHost() == null ? null : uri;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static Set<String> readCommandNames(FileConfiguration config, String path, Set<String> defaults) {
        List<String> source = config.contains(path) ? config.getStringList(path) : List.copyOf(defaults);
        Set<String> result = new LinkedHashSet<>();
        for (String configuredName : source) {
            if (configuredName == null) {
                continue;
            }
            String name = configuredName.trim().toLowerCase(Locale.ROOT);
            while (name.startsWith("/")) {
                name = name.substring(1);
            }
            int namespaceSeparator = name.lastIndexOf(':');
            if (namespaceSeparator >= 0) {
                name = name.substring(namespaceSeparator + 1);
            }
            if (!name.isBlank() && name.length() <= 32
                    && name.chars().allMatch(character -> Character.isLetterOrDigit(character)
                    || character == '_' || character == '-')) {
                result.add(name);
            }
            if (result.size() >= 64) {
                break;
            }
        }
        return Set.copyOf(result);
    }

    private static Set<String> readOptionalTerms(List<String> configuredTerms) {
        if (configuredTerms == null || configuredTerms.isEmpty()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String configuredTerm : configuredTerms) {
            if (configuredTerm == null || configuredTerm.length() > 64 || result.size() >= 128) {
                continue;
            }
            String term = Normalizer.normalize(configuredTerm.trim(), Normalizer.Form.NFKC)
                    .toLowerCase(Locale.ROOT);
            if (!term.isBlank()) {
                result.add(term);
            }
        }
        return Set.copyOf(result);
    }

    private static Set<String> readTerms(List<String> configuredTerms, Set<String> defaults) {
        if (configuredTerms == null || configuredTerms.isEmpty()) {
            return defaults;
        }
        Set<String> result = new LinkedHashSet<>();
        for (String configuredTerm : configuredTerms) {
            if (configuredTerm == null || configuredTerm.length() > 64 || result.size() >= 128) {
                continue;
            }
            String term = Normalizer.normalize(configuredTerm.trim(), Normalizer.Form.NFKC)
                    .toLowerCase(Locale.ROOT);
            if (!term.isBlank()) {
                result.add(term);
            }
        }
        return result.isEmpty() ? defaults : Set.copyOf(result);
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String validPermission(String permission, String fallback) {
        if (permission == null || permission.isBlank() || permission.length() > 128) {
            return fallback;
        }
        return permission.trim();
    }

    private static String normalizeConfiguredHost(String configuredHost) {
        if (configuredHost == null) {
            return "";
        }

        String host = configuredHost.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("*.")) {
            host = host.substring(2);
        }
        while (host.startsWith(".")) {
            host = host.substring(1);
        }
        while (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }

        if (host.isEmpty() || host.contains("/") || host.contains(":") || host.contains(" ")) {
            return "";
        }
        try {
            return IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }
}
