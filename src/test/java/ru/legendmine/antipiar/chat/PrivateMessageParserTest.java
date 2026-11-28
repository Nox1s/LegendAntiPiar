package ru.legendmine.antipiar.chat;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PrivateMessageParserTest {

    private static final Set<String> WITH_TARGET = Set.of("msg", "tell", "w", "whisper");
    private static final Set<String> WITHOUT_TARGET = Set.of("r", "reply");

    @Test
    void extractsMessageFromMsgAndTellCommands() {
        assertEquals("заходи на сервер example.ru", PrivateMessageParser.extractMessage(
                "/msg Player заходи на сервер example.ru", WITH_TARGET, WITHOUT_TARGET));
        assertEquals("hello there", PrivateMessageParser.extractMessage(
                "/tell Player hello there", WITH_TARGET, WITHOUT_TARGET));
    }

    @Test
    void extractsWholeReplyTextWithoutRecipient() {
        assertEquals("заходи к нам", PrivateMessageParser.extractMessage(
                "/r заходи к нам", WITH_TARGET, WITHOUT_TARGET));
        assertEquals("hello", PrivateMessageParser.extractMessage(
                "/reply hello", WITH_TARGET, WITHOUT_TARGET));
    }

    @Test
    void handlesNamespacedCommandsAndIgnoresUnconfiguredCommands() {
        assertEquals("server.example", PrivateMessageParser.extractMessage(
                "/essentials:msg Player server.example", WITH_TARGET, WITHOUT_TARGET));
        assertNull(PrivateMessageParser.extractMessage(
                "/home server.example", WITH_TARGET, WITHOUT_TARGET));
    }

    @Test
    void extractedPrivateMessageCanBePassedThroughTheSameAdvertisementDetector() {
        MessageNormalizer normalizer = new MessageNormalizer();
        AdvertisementDetector detector = new AdvertisementDetector();
        String privateText = PrivateMessageParser.extractMessage(
                "/msg Player заходи на сервер MC NEXUZ RY", WITH_TARGET, WITHOUT_TARGET);

        DetectionReason result = detector.detect(
                normalizer.normalize(privateText), true, true, true, Set.of(),
                Set.of("заходи", "заходи на сервер"), Set.of("сервер", "minecraft", "mc"),
                Set.of("nexuz", "nexuz ry", "nexuz ru"), normalizer
        );
        assertEquals(DetectionReason.BLOCKED_PHRASE, result);
    }

    @Test
    void catchesTheProvidedInvitationExamplesInsidePrivateCommands() {
        MessageNormalizer normalizer = new MessageNormalizer();
        AdvertisementDetector detector = new AdvertisementDetector();
        Set<String> invitationTerms = Set.of("заходи", "заходи к нам", "заходи на сервер");
        Set<String> contextTerms = Set.of("сервер", "minecraft", "mc");
        Set<String> blockedPhrases = Set.of("nexuz", "nexuz ry", "nexuz ru");

        String msgText = PrivateMessageParser.extractMessage(
                "/msg Player ЗАХОДИ НА СЕРВЕР MC NEXUZ RY", WITH_TARGET, WITHOUT_TARGET);
        assertEquals(DetectionReason.BLOCKED_PHRASE, detector.detect(
                normalizer.normalize(msgText), true, true, true, Set.of(),
                invitationTerms, contextTerms, blockedPhrases, normalizer));

        String replyText = PrivateMessageParser.extractMessage(
                "/r ГОВНО СЕРВЕР ЗАХОДИ К НАМ", WITH_TARGET, WITHOUT_TARGET);
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION, detector.detect(
                normalizer.normalize(replyText), true, true, true, Set.of(),
                invitationTerms, contextTerms, blockedPhrases, normalizer));
    }

    @Test
    void ignoresMissingMessageText() {
        assertNull(PrivateMessageParser.extractMessage("/msg Player", WITH_TARGET, WITHOUT_TARGET));
        assertNull(PrivateMessageParser.extractMessage("/r   ", WITH_TARGET, WITHOUT_TARGET));
    }
}
