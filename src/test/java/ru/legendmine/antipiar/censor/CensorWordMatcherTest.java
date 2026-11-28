package ru.legendmine.antipiar.censor;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CensorWordMatcherTest {

    private final CensorWordMatcher matcher = new CensorWordMatcher(
            Set.of("бля", "блать", "пизд", "хуй", "сука", "мудак", "idiot")
    );

    @Test
    void detectsRootsAndInflectedForms() {
        assertTrue(matcher.matches("БЛЯТЬ"));
        assertTrue(matcher.matches("пиздец"));
        assertTrue(matcher.matches("суками"));
        assertTrue(matcher.matches("IDIOT"));
    }

    @Test
    void handlesCommonLeetspeakVariants() {
        assertTrue(matcher.matches("бл4ть"));
    }

    @Test
    void doesNotMatchUnrelatedWords() {
        assertFalse(matcher.matches("привет"));
        assertFalse(matcher.matches("сервер"));
    }

    @Test
    void censorsOnlyMatchedWordsAndKeepsPunctuation() {
        assertEquals("Ты *** и ***!", matcher.censorPlainText("Ты мудак и блять!", "***"));
    }

    @Test
    void keepsOrdinaryChatMessagesUnchanged() {
        assertEquals("Привет всем! Как дела?", matcher.censorPlainText("Привет всем! Как дела?", "***"));
        assertEquals("Добро пожаловать на сервер", matcher.censorPlainText("Добро пожаловать на сервер", "***"));
        assertEquals("Сегодня хороший день", matcher.censorPlainText("Сегодня хороший день", "***"));
    }
}
