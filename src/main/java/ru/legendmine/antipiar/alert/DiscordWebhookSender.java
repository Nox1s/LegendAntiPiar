package ru.legendmine.antipiar.alert;

import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.config.PluginSettings;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Асинхронная отправка embed-уведомлений в Discord через Webhook без блокировки игрового/чат-потока. */
public final class DiscordWebhookSender implements AutoCloseable {

    private final Logger logger;
    private final HttpClient httpClient;
    private final ExecutorService executor;
    private final LongAdder droppedWebhooks = new LongAdder();

    public DiscordWebhookSender(Logger logger) {
        this.logger = logger;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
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
            HttpRequest request = HttpRequest.newBuilder(webhookUri)
                    .timeout(Duration.ofMillis(settings.discordTimeoutMillis()))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 429) {
                logger.warning("Discord Webhook ограничил частоту запросов (HTTP 429). Увеличьте alerts.cooldown-seconds.");
            } else if (status < 200 || status >= 300) {
                logger.warning("Discord Webhook вернул статус " + status + ": " + limit(response.body(), 200));
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            logger.log(Level.WARNING, "Не удалось отправить Discord-уведомление: " + exception.getMessage());
        }
    }

    static String buildEmbedJson(AlertPayload payload, PluginSettings settings) {
        int color = switch (payload.reason()) {
            case IP_ADDRESS, LINK, OBFUSCATED_ADDRESS -> 0xFB7185;
            case ADVERTISEMENT_INVITATION, BLOCKED_PHRASE, REPEATED_INVITATION -> 0xFBBF24;
            case NEW_PLAYER_DELAY, NONE -> 0xA78BFA;
        };

        String safeMessage = sanitizeCodeBlock(limit(payload.rawMessage(), 512));
        StringBuilder json = new StringBuilder(512);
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
        appendField(json, "Канал", payload.source().displayName(), true);
        json.append(',');
        appendField(json, "Причина", formatReason(payload.reason()), true);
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
    }
}
