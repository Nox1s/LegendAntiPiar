package ru.legendmine.antipiar.alert;

import org.junit.jupiter.api.Test;
import ru.legendmine.antipiar.api.ChannelType;
import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.config.PluginSettings;
import ru.legendmine.antipiar.config.PluginSettings.DiscordProxySettings;

import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordWebhookSenderTest {

    @Test
    void escapesJsonAndDisablesMentions() {
        PluginSettings settings = new PluginSettings(
                0L,
                true,
                "legendantipiar.bypass",
                "legendantipiar.bypass.delay",
                "legendantipiar.alerts",
                true, true, true, true,
                true, Set.of(), Set.of(), Set.of(),
                true, true,
                true, "***", Set.of(),
                2, 15_000L,
                Set.of(), Set.of(), Set.of(), Set.of(),
                3_000L, true, true, null,
                true, URI.create("https://discord.com/api/webhooks/1/abc"),
                "LegendAntiPiar", "", 5_000,
                DiscordProxySettings.DISABLED,
                false, false, 30
        );

        AlertPayload payload = new AlertPayload(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "BadPlayer",
                ChannelType.PUBLIC_CHAT,
                "Публичный чат",
                ModerationReason.LINK,
                "evil.ru",
                "@everyone \"quote\" ```evil```",
                Instant.parse("2026-12-03T21:00:00Z")
        );

        String json = DiscordWebhookSender.buildEmbedJson(payload, settings);

        assertTrue(json.contains("\"allowed_mentions\":{\"parse\":[]}"));
        assertTrue(json.contains("\\\"quote\\\""));
        assertTrue(json.contains("`evil.ru`"));
        assertFalse(json.contains("```evil```"));
        assertTrue(json.contains("'''evil'''"));
    }

    @Test
    void disablesInvalidProxySettings() {
        DiscordProxySettings emptyHost = new DiscordProxySettings(
                true, DiscordProxySettings.ProxyType.HTTP, " ", 8080, "user", "pass"
        );
        DiscordProxySettings badPort = new DiscordProxySettings(
                true, DiscordProxySettings.ProxyType.SOCKS, "127.0.0.1", 0, "", ""
        );
        DiscordProxySettings valid = new DiscordProxySettings(
                true, DiscordProxySettings.ProxyType.SOCKS, "127.0.0.1", 1080, "user", "pass"
        );

        assertFalse(emptyHost.enabled());
        assertFalse(badPort.enabled());
        assertTrue(valid.enabled());
        assertTrue(valid.hasCredentials());
    }
}
