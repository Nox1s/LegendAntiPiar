package ru.legendmine.antipiar.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessageNormalizerTest {

    private final MessageNormalizer normalizer = new MessageNormalizer();

    @Test
    void removesZeroWidthFormattingCharacters() {
        assertEquals("example.com", normalizer.normalize("Exa\u200Bmple.com"));
    }

    @Test
    void appliesUnicodeCompatibilityNormalizationAndLowerCase() {
        assertEquals("abc123", normalizer.normalize("ＡＢＣ１２３"));
    }


    @Test
    void normalizesUnicodeDecimalDigits() {
        assertEquals("192.168.1.25", normalizer.normalize("١٩٢.١٦٨.١.٢٥"));
    }

    @Test
    void usesDifferentFoldingForPhrasesAndAddresses() {
        String message = normalizer.normalize("N3XUZ");
        assertEquals("nexuz", normalizer.foldLookalikes(message));
        assertEquals("n3xuz", normalizer.foldAddressLookalikes(message));
    }

    @Test
    void handlesNullAndEmptyInput() {
        assertEquals("", normalizer.normalize(null));
        assertEquals("", normalizer.normalize(""));
    }
}
