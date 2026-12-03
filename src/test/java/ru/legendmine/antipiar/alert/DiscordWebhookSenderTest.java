package ru.legendmine.antipiar.alert;

import org.junit.jupiter.api.Test;
import ru.legendmine.antipiar.api.ModerationReason;
import ru.legendmine.antipiar.config.PluginSettings;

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
                "legendantipiar.bypass",
                "legendantipiar.bypass.delay",
                "legendantipiar.alerts",
                true, true, true, true,
                true, Set.of(), Set.of(),
                true, "***", Set.of(),
                2, 15_000L,
                Set.of(), Set.of(), Set.of(), Set.of(),
                3_000L, true, true, null,
                true, URI.create("https://discord.com/api/webhooks/1/abc"),
                "LegendAntiPiar", "", 5_000,
                false, false, 30
        );

        AlertPayload payload = new AlertPayload(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "BadPlayer",
                AlertPayload.ModerationSource.PUBLIC_CHAT,
                ModerationReason.LINK,
                "@everyone \"quote\" ```evil```",
                Instant.parse("2026-12-03T21:00:00Z")
        );

        String json = DiscordWebhookSender.buildEmbedJson(payload, settings);

        assertTrue(json.contains("\"allowed_mentions\":{\"parse\":[]}"));
        assertTrue(json.contains("\\\"quote\\\""));
        assertFalse(json.contains("```evil```"));
        assertTrue(json.contains("'''evil'''"));
    }
}
