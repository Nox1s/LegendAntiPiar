package ru.legendmine.antipiar.chat;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdvertisementDetectorTest {

    private static final Set<String> INVITATIONS = Set.of(
            "заходи", "заходите", "зайди", "залетай", "залетай на сервер", "приходи",
            "играй у нас", "подключайся", "join us", "join our", "play on", "visit our server", "come play"
    );
    private static final Set<String> SERVER_CONTEXT = Set.of(
            "сервер", "серв", "сервере", "server", "minecraft", "майнкрафт", "mc", "ip"
    );

    private final AdvertisementDetector detector = new AdvertisementDetector();
    private final MessageNormalizer normalizer = new MessageNormalizer();

    @Test
    void detectsValidIpv4Address() {
        assertEquals(DetectionReason.IP_ADDRESS, detect("заходи на 192.168.10.25", true, true, Set.of()));
    }

    @Test
    void detectsIpv6WithoutBlockingClockTimes() {
        assertEquals(DetectionReason.IP_ADDRESS, detect("адрес 2001:db8::1", true, true, Set.of()));
        assertEquals(DetectionReason.IP_ADDRESS,
                detect("адрес 2001:0db8:0000:0000:0000:ff00:0042:8329", true, true, Set.of()));
        assertEquals(DetectionReason.IP_ADDRESS,
                detect("server ::ffff:192.0.2.1", true, true, Set.of()));
        assertNull(detect("встречаемся в 12:30:45", true, false, Set.of()));
    }

    @Test
    void detectsIpWrittenAsSeparatedOctetsOnlyWhenLabeled() {
        assertEquals(DetectionReason.IP_ADDRESS, detect("IP 192 168 1 25", true, true, Set.of()));
        assertEquals(DetectionReason.IP_ADDRESS, detect("адрес: 192:168:1:25", true, true, Set.of()));
        assertNull(detect("числа 192 168 1 25", true, true, Set.of()));
    }

    @Test
    void detectsIpv4WithObfuscatedDots() {
        assertEquals(DetectionReason.IP_ADDRESS,
                detect("подключайся 192[.]168[.]10[.]25", true, true, Set.of()));
    }

    @Test
    void detectsIpv4WithBracketedDotWord() {
        assertEquals(DetectionReason.IP_ADDRESS,
                detect("подключайся 192[dot]168[dot]10[dot]25", true, true, Set.of()));
        assertEquals(DetectionReason.IP_ADDRESS,
                detect("подключайся 192(точка)168(точка)10(точка)25", true, true, Set.of()));
    }

    @Test
    void detectsUrlAndPlainDomain() {
        assertEquals(DetectionReason.LINK, detect("смотри https://example.com/path", true, true, Set.of()));
        assertEquals(DetectionReason.LINK, detect("наш сайт example.org", true, true, Set.of()));
    }

    @Test
    void detectsInternationalizedDomains() {
        assertEquals(DetectionReason.LINK, detect("сайт контакт.рф", true, true, Set.of()));
    }

    @Test
    void allowsConfiguredHostAndItsSubdomains() {
        assertNull(detect("официальный сайт play.example.com", true, true, Set.of("example.com")));
    }

    @Test
    void doesNotAllowLookalikeHostSuffixes() {
        assertEquals(DetectionReason.LINK,
                detect("сайт notexample.com", true, true, Set.of("example.com")));
    }

    @Test
    void allowsExactConfiguredHost() {
        assertNull(detect("официальный сайт example.com", true, true, Set.of("example.com")));
    }

    @Test
    void detectsTheAdvertisementFromTheReportedServerLog() {
        String message = normalizer.normalize("ЗАХОДИ НА СЕРВЕР MC NEXUZ RU");
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect(message, true, true, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("ГОВНО СЕРВЕР ЗАХОДИ К НАМ", true, true, Set.of()));
    }

    @Test
    void detectsTheExactNexuzRyCampaignFromTheServerLog() {
        String message = normalizer.normalize("ЗАХОДИ НА СЕРВЕР MC NEXUZ RY");
        assertEquals(DetectionReason.BLOCKED_PHRASE,
                detector.detect(message, true, true, true, Set.of(), INVITATIONS,
                        SERVER_CONTEXT, Set.of("nexuz", "nexuz ry", "nexuz ru"), normalizer));
    }

    @Test
    void detectsCompactCampaignNamesAndWhitelistDoesNotBypassThem() {
        String message = normalizer.normalize("заходи на сервер N3XUZRY.example.com");
        assertEquals(DetectionReason.BLOCKED_PHRASE,
                detector.detect(message, true, true, true, Set.of("example.com"), INVITATIONS,
                        SERVER_CONTEXT, Set.of("nexuzry"), normalizer));
    }

    @Test
    void detectsCommonInvitationVariantsAndSeparatorObfuscation() {
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("ПРИХОДИ НА СЕРВЕР, У НАС ВЫЖИВАНИЕ", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("ИГРАЙ У НАС НА СЕРВЕРЕ", true, false, Set.of()));
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect("з а х о д и н а с е р в е р m c n e x u z r y", true, true, Set.of()));
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect("заходи на сервер mc nexuz dot ry", true, true, Set.of()));
    }

    @Test
    void detectsInviteFollowedBySeparatedDomainWithoutServerWord() {
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect("заходи к NEXUZ RU", true, true, Set.of()));
    }

    @Test
    void detectsCyrillicDomainSuffixAndLookalikeLetters() {
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect("заходи на сервер МC NЕXUЗ РУ", true, true, Set.of()));
    }

    @Test
    void detectsServerDomainWrittenWithSpacesAndMixedAlphabet() {
        String message = normalizer.normalize("ЗАХОДИ НА СЕРВЕР МC NEXUZ R U");
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect(message, true, true, Set.of()));
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect("ЗАХОДИ НА СЕРВЕР M C N E X U Z R U", true, true, Set.of()));
    }

    @Test
    void detectsPseudoSuffixTyposInExplicitServerContext() {
        assertEquals(DetectionReason.OBFUSCATED_ADDRESS,
                detect("mc nexuz ry", true, true, Set.of()));
    }

    @Test
    void detectsInvitationWithoutAnyAddress() {
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("заходи на сервер, у нас анархия", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("play on our server", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("join our minecraft server", true, false, Set.of()));
    }

    @Test
    void detectsInvitationsUsingTheAbbreviatedServerWord() {
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("заходи на серв", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("заходи на лучший серв", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("заходи на серв ametmine", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("заходи на лучший серв ametmine", true, false, Set.of()));
    }

    @Test
    void abbreviatedServerContextDoesNotMatchUnrelatedWordsOrMessages() {
        assertNull(detect("заходи на сервис вечером", true, false, Set.of()));
        assertNull(detect("лучший серв", true, false, Set.of()));
        assertNull(detect("заходи ко мне вечером", true, false, Set.of()));
    }

    @Test
    void doesNotBlockOneStandaloneInvitation() {
        assertNull(detect("заходи", true, true, Set.of()));
        assertNull(detect("play", true, true, Set.of()));
        assertTrue(detector.isStandaloneInvitation("заходи", INVITATIONS, SERVER_CONTEXT, normalizer));
        assertFalse(detector.isStandaloneInvitation("I come from Amsterdam", INVITATIONS, SERVER_CONTEXT, normalizer));
        assertTrue(detector.isStandaloneInvitation("з-а-х-о-д-и", INVITATIONS, SERVER_CONTEXT, normalizer));
        assertTrue(detector.isStandaloneInvitation("ЗАХОДИ!!!", INVITATIONS, SERVER_CONTEXT, normalizer));
        assertFalse(detector.isStandaloneInvitation("заходи ко мне вечером", INVITATIONS, SERVER_CONTEXT, normalizer));
    }

    @Test
    void blocksTheSecondStandaloneInvitationWithTheDefaultThreshold() {
        RepeatedInvitationTracker tracker = new RepeatedInvitationTracker(2, 15_000);
        java.util.UUID player = java.util.UUID.randomUUID();
        assertFalse(tracker.record(player, 1_000_000_000L));
        assertTrue(tracker.record(player, 9_000_000_000L));
    }

    @Test
    void detectsRepeatedInvitationsEvenWhenTheTextChanges() {
        RepeatedInvitationTracker tracker = new RepeatedInvitationTracker(3, 15_000);
        java.util.UUID player = java.util.UUID.randomUUID();
        assertFalse(tracker.record(player, 1_000_000_000L));
        assertFalse(tracker.record(player, 2_000_000_000L));
        assertTrue(tracker.record(player, 3_000_000_000L));
    }

    @Test
    void usesSlidingWindowForRepeatedInvitations() {
        RepeatedInvitationTracker tracker = new RepeatedInvitationTracker(3, 15_000);
        java.util.UUID player = java.util.UUID.randomUUID();
        assertFalse(tracker.record(player, 1_000_000_000L));
        assertFalse(tracker.record(player, 14_900_000_000L));
        // Все три сообщения находятся в одном 15-секундном окне.
        assertTrue(tracker.record(player, 15_100_000_000L));

        tracker.reset(player);
        assertFalse(tracker.record(player, 1_000_000_000L));
        assertFalse(tracker.record(player, 15_500_000_000L));
        // Первое сообщение старше окна: двух оставшихся приглашений недостаточно для блокировки.
        assertFalse(tracker.record(player, 16_100_000_000L));
        assertTrue(tracker.record(player, 17_000_000_000L));
    }

    @Test
    void doesNotTreatWelcomeAsAJoinInvitation() {
        assertNull(detect("welcome to the community", true, true, Set.of()));
        assertNull(detect("welcome to the server", true, true, Set.of()));
        assertNull(detect("I come from Amsterdam and our server is offline", true, true, Set.of()));
        assertNull(detect("the desktop is ready", true, true, Set.of()));
    }

    @Test
    void detectsSpacedAndPunctuatedInvitationWords() {
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("з-а-х-о-д-и на наш сервер", true, false, Set.of()));
        assertEquals(DetectionReason.ADVERTISEMENT_INVITATION,
                detect("j.o.i.n our minecraft server", true, false, Set.of()));
    }

    @Test
    void doesNotTreatOrdinaryInvitationWithoutServerContextAsAdvertisement() {
        assertNull(detect("заходи ко мне вечером", true, false, Set.of()));
    }

    @Test
    void doesNotMatchInvalidIpv4() {
        assertNull(detect("адрес 999.999.999.999", true, false, Set.of()));
    }

    @Test
    void respectsDisabledChecks() {
        assertNull(detect("https://example.com 192.168.1.1", false, false, Set.of()));
    }



    @Test
    void preservesDigitsWhenCheckingWhitelistedDomains() {
        String message = normalizer.normalize("join our minecraft server example1.com");
        assertNull(detector.detect(message, true, true, false, Set.of("example1.com"),
                INVITATIONS, SERVER_CONTEXT, Set.of(), normalizer));
        assertEquals(DetectionReason.LINK, detector.detect(message, true, true, false, Set.of(),
                INVITATIONS, SERVER_CONTEXT, Set.of(), normalizer));
    }

    @Test
    void detectsCustomBlockedPhrasesWithObfuscation() {
        assertEquals(DetectionReason.BLOCKED_PHRASE,
                detector.detect(normalizer.normalize("N E X U Z RY"), true, true, true,
                        Set.of(), INVITATIONS, SERVER_CONTEXT, Set.of("nexuz"), normalizer));
    }

    @Test
    void whitelistedCompactServiceAddressIsAllowed() {
        assertNull(detector.detect(normalizer.normalize("join our discord gg"), true, true, true,
                Set.of("discord.gg"), INVITATIONS, SERVER_CONTEXT, Set.of(), normalizer));
    }

    private DetectionReason detect(String text, boolean blockIp, boolean blockLinks, Set<String> allowedHosts) {
        return detector.detect(normalizer.normalize(text), blockIp, blockLinks, true,
                allowedHosts, INVITATIONS, SERVER_CONTEXT, Set.of(), normalizer);
    }
}
