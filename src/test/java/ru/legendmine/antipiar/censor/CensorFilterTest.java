package ru.legendmine.antipiar.censor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CensorFilterTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void keepsOrdinaryMessageUnchanged() {
        CensorFilter filter = configuredFilter();
        String message = "Привет всем! Как дела?";

        assertEquals(message, PLAIN.serialize(filter.censor(Component.text(message))));
    }

    @Test
    void masksOnlyMatchedWords() {
        CensorFilter filter = configuredFilter();
        String message = "Ты мудак и блять!";

        assertEquals("Ты *** и ***!", PLAIN.serialize(filter.censor(Component.text(message))));
    }

    private static CensorFilter configuredFilter() {
        CensorFilter filter = new CensorFilter();
        filter.configure(Set.of("бля", "еб", "пизд", "хуй", "сука", "мудак"), "***");
        return filter;
    }
}
