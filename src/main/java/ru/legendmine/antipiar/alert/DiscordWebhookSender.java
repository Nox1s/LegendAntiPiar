package ru.legendmine.antipiar.alert;

import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.config.PluginSettings;
import ru.legendmine.antipiar.config.PluginSettings.DiscordProxySettings;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.PasswordAuthentication;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Асинхронная отправка embed-уведомлений в Discord через Webhook без блокировки игрового/чат-потока.
 * Поддерживает прямое подключение, HTTP-прокси (HttpClient) и SOCKS-прокси (HttpURLConnection).
 */
public final class DiscordWebhookSender implements AutoCloseable {

    private final Logger logger;
    private final ExecutorService executor;
    private final LongAdder droppedWebhooks = new LongAdder();
    private final Object clientLock = new Object();

    private DiscordProxySettings cachedProxySettings;
    private HttpClient cachedHttpClient;

    public DiscordWebhookSender(Logger logger) {
        this.logger = logger;
        this.executor = new ThreadPoolExecutor(
                1, 1,
                0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(128),
                runnable -> {
                    Thread thread = new Thread(runnable, "LegendAntiPiar-Discord");
                    thread.setDaemon(true);
                    return thread;
                },
                (runnable, pool) -> droppedWebhooks.increment()
        );
    }

    public void sendAsync(AlertPayload payload, PluginSettings settings) {
        if (!settings.discordAlertEnabled()) {
            return;
        }
        URI webhookUri = settings.discordWebhookUri();
        if (webhookUri == null) {
            return;
        }
        executor.execute(() -> sendBlocking(payload, settings, webhookUri));
    }

    private void sendBlocking(AlertPayload payload, PluginSettings settings, URI webhookUri) {
        try {
            String json = buildEmbedJson(payload, settings);
            DiscordProxySettings proxy = settings.discordProxy();
            if (proxy.enabled() && proxy.type() == DiscordProxySettings.ProxyType.SOCKS) {
                sendViaSocksProxy(webhookUri, json, settings.discordTimeoutMillis(), proxy);
            } else {
                sendViaHttpClient(webhookUri, json, settings.discordTimeoutMillis(), proxy);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            logger.log(Level.WARNING, "Не удалось отправить Discord-уведомление: " + exception.getMessage());
        }
    }

    private void sendViaHttpClient(URI webhookUri,
                                   String json,
                                   int timeoutMillis,
                                   DiscordProxySettings proxy) throws IOException, InterruptedException {
        HttpClient client = getOrCreateHttpClient(proxy);
        HttpRequest request = HttpRequest.newBuilder(webhookUri)
                .timeout(Duration.ofMillis(timeoutMillis))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        handleResponseStatus(response.statusCode(), response.body());
    }

    private void sendViaSocksProxy(URI webhookUri,
                                   String json,
                                   int timeoutMillis,
                                   DiscordProxySettings proxySettings) throws IOException {
        Proxy socksProxy = new Proxy(
                Proxy.Type.SOCKS,
                new InetSocketAddress(proxySettings.host(), proxySettings.port())
        );
        HttpURLConnection connection = (HttpURLConnection) webhookUri.toURL().openConnection(socksProxy);
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(timeoutMillis);
        connection.setReadTimeout(timeoutMillis);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (proxySettings.hasCredentials()) {
            connection.setAuthenticator(createAuthenticator(proxySettings));
        }

        byte[] payloadBytes = json.getBytes(StandardCharsets.UTF_8);
        connection.setFixedLengthStreamingMode(payloadBytes.length);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(payloadBytes);
        }

        int status = connection.getResponseCode();
        String body = readResponseBody(status >= 400 ? connection.getErrorStream() : connection.getInputStream());
        connection.disconnect();
        handleResponseStatus(status, body);
    }

    private void handleResponseStatus(int status, String body) {
        if (status == 429) {
            logger.warning("Discord Webhook ограничил частоту запросов (HTTP 429). Увеличьте alerts.cooldown-seconds.");
        } else if (status < 200 || status >= 300) {
            logger.warning("Discord Webhook вернул статус " + status + ": " + limit(body, 200));
        }
    }

    private HttpClient getOrCreateHttpClient(DiscordProxySettings proxy) {
        synchronized (clientLock) {
            if (cachedHttpClient != null && proxy.equals(cachedProxySettings)) {
                return cachedHttpClient;
            }
            HttpClient previous = cachedHttpClient;
            HttpClient.Builder builder = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5));
            if (proxy.enabled() && proxy.type() == DiscordProxySettings.ProxyType.HTTP) {
                builder.proxy(ProxySelector.of(new InetSocketAddress(proxy.host(), proxy.port())));
                if (proxy.hasCredentials()) {
                    builder.authenticator(createAuthenticator(proxy));
                }
            }
            cachedProxySettings = proxy;
            cachedHttpClient = builder.build();
            closeClientQuietly(previous);
            return cachedHttpClient;
        }
    }

    private static void closeClientQuietly(HttpClient client) {
        if (client != null) {
            try {
                client.close();
            } catch (RuntimeException ignored) {
                // Best-effort закрытие пула соединений старого HttpClient.
            }
        }
    }

    private static Authenticator createAuthenticator(DiscordProxySettings proxy) {
        return new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                if (getRequestorType() == RequestorType.PROXY) {
                    return new PasswordAuthentication(proxy.username(), proxy.password().toCharArray());
                }
                return null;
            }
        };
    }

    private static String readResponseBody(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (stream) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static String buildEmbedJson(AlertPayload payload, PluginSettings settings) {
        int color = switch (payload.reason()) {
            case IP_ADDRESS, LINK, OBFUSCATED_ADDRESS -> 0xFB7185;
            case ADVERTISEMENT_INVITATION, BLOCKED_PHRASE, REPEATED_INVITATION -> 0xFBBF24;
            case NEW_PLAYER_DELAY, NONE -> 0xA78BFA;
        };

        String safeMessage = sanitizeCodeBlock(limit(payload.rawMessage(), 512));
        StringBuilder json = new StringBuilder(640);
        json.append('{');
        // Запрещаем любые @everyone / @here / @role пинги из текста игрока.
        json.append("\"allowed_mentions\":{\"parse\":[]},");
        if (!settings.discordUsername().isBlank()) {
            json.append("\"username\":\"").append(escapeJson(settings.discordUsername())).append("\",");
        }
        if (!settings.discordAvatarUrl().isBlank()) {
            json.append("\"avatar_url\":\"").append(escapeJson(settings.discordAvatarUrl())).append("\",");
        }
        json.append("\"embeds\":[{");
        json.append("\"title\":\"⚠ Обнаружен риск пиара\",");
        json.append("\"color\":").append(color).append(',');
        json.append("\"timestamp\":\"").append(payload.timestamp().toString()).append("\",");
        json.append("\"fields\":[");
        appendField(json, "Игрок", payload.playerName() + " (`" + payload.playerId() + "`)", true);
        json.append(',');
        appendField(json, "Канал", payload.channelDisplayName(), true);
        json.append(',');
        appendField(json, "Причина", formatReason(payload.reason()), true);
        if (!payload.matchedFragment().isBlank()) {
            json.append(',');
            appendField(json, "Совпадение", "`" + sanitizeInlineCode(limit(payload.matchedFragment(), 96)) + "`", false);
        }
        json.append(',');
        appendField(json, "Сообщение", "```text\n" + safeMessage + "\n```", false);
        json.append("],");
        json.append("\"footer\":{\"text\":\"LegendAntiPiar · Защита чата\"}");
        json.append("}]}");
        return json.toString();
    }

    private static void appendField(StringBuilder json, String name, String value, boolean inline) {
        json.append("{\"name\":\"").append(escapeJson(name))
                .append("\",\"value\":\"").append(escapeJson(value))
                .append("\",\"inline\":").append(inline).append('}');
    }

    private static String formatReason(ModerationReason reason) {
        return switch (reason) {
            case IP_ADDRESS -> "IP-адрес";
            case LINK -> "Ссылка / домен";
            case OBFUSCATED_ADDRESS -> "Маскированный адрес";
            case ADVERTISEMENT_INVITATION -> "Рекламное приглашение";
            case BLOCKED_PHRASE -> "Запрещённая фраза";
            case REPEATED_INVITATION -> "Повторные приглашения";
            case NEW_PLAYER_DELAY -> "Ограничение новичка";
            case NONE -> "Без причины";
        };
    }

    private static String sanitizeCodeBlock(String text) {
        return text.replace("```", "'''");
    }

    private static String sanitizeInlineCode(String text) {
        return text.replace('`', '\'');
    }

    private static String limit(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    private static String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    public long droppedWebhooks() {
        return droppedWebhooks.sum();
    }

    @Override
    public void close() {
        executor.shutdownNow();
        synchronized (clientLock) {
            closeClientQuietly(cachedHttpClient);
            cachedHttpClient = null;
        }
    }
}
