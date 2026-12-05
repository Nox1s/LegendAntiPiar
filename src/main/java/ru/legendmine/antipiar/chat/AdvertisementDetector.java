package ru.legendmine.antipiar.chat;

import java.net.IDN;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Быстрый локальный детектор ссылок, IP, маскировок адресов и рекламных приглашений. */
public final class AdvertisementDetector {

    private static final String COMPACT_TLD = "(?:ru|ry|com|net|org|gg|su|xyz|site|shop|online|store|club|live|me|io|mobi|host|tech|рф)";

    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "(?<![\\d.])(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)"
                    + "(?:\\s*\\.\\s*(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}(?![\\d.])"
    );
    private static final Pattern IPV4_WITH_SPACES_PATTERN = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])(?:ip|айпи|адрес|address|server|сервер)"
                    + "\\s*[:=\\-]?\\s*"
                    + "(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)"
                    + "(?:[\\s,;:/-]+(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}"
                    + "(?![\\d])"
    );
    private static final Pattern IPV4_WITH_GAME_PORT_PATTERN = Pattern.compile(
            "(?<![\\d.])(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)"
                    + "(?:[\\s,_-]+(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}"
                    + "\\s*[:\\s]\\s*(?:1913[23]|25\\d{3})(?![\\d])"
    );
    private static final Pattern IPV6_CANDIDATE_PATTERN = Pattern.compile(
            "(?i)(?<![0-9a-f:])(?:[0-9a-f]{0,4}:){1,7}"
                    + "(?:[0-9a-f]{0,4}|(?:\\d{1,3}\\.){3}\\d{1,3})(?![0-9a-f:])"
    );
    private static final Pattern DOT_WORD_PATTERN = Pattern.compile(
            "(?iu)(?:\\s*(?:"
                    + "\\[\\s*(?:\\.|dot|точка)\\s*\\]"
                    + "|\\(\\s*(?:\\.|dot|точка)\\s*\\)"
                    + "|\\{\\s*(?:\\.|dot|точка)\\s*\\}"
                    + "|\\bd[\\s_-]+o[\\s_-]+t\\b|\\b(?:dot|точка)\\b|[。．｡])\\s*)"
    );
    private static final Pattern URL_PREFIX_PATTERN = Pattern.compile("(?i)hxxps?\\s*[:：]\\s*/\\s*/");
    private static final Pattern DOMAIN_PATTERN = Pattern.compile(
            "(?<![\\p{L}\\p{N}_@-])"
                    + "(?:(?:https?://)|(?:hxxps?://))?"
                    + "(?:www\\.)?"
                    + "((?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?\\.)+[\\p{L}]{2,63})"
                    + "(?::\\d{1,5})?(?:/[^\\s]*)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern SEPARATED_HOST_PATTERN = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])"
                    + "(?:(mc|play|server|сервер|ip|айпи)[\\s._-]+)?"
                    + "([a-z0-9][a-z0-9-]{2,30})[\\s._:/,-]+"
                    + "(" + buildSeparatedTldPattern() + ")"
                    + "(?![\\p{L}\\p{N}])"
    );
    private static final Pattern SPLIT_CHARACTER_HOST_PATTERN = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])"
                    + "([a-z0-9](?:[\\s._-]+[a-z0-9]){2,30})[\\s._:/,-]+"
                    + "(" + buildSeparatedTldPattern() + ")"
                    + "(?![\\p{L}\\p{N}])"
    );
    private static final Pattern COMPACT_SERVER_HOST_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9])(?:mc|play|server|ip)([a-z0-9]{3,30})(" + COMPACT_TLD + ")(?![a-z0-9])"
    );
    private static final Pattern COMPACT_DOMAIN_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9])([a-z0-9]{3,30})(" + COMPACT_TLD + ")(?![a-z0-9])"
    );
    private static final Pattern COMPACT_SERVICE_ADDRESS_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9])(?:discord(?:gg|com)|telegram(?:me|org)|whatsapp(?:com|net)|vkcom|tme|iplogger)(?![a-z0-9])"
    );
    private static final int MAX_INVITATION_LENGTH = 96;
    private static final int MAX_FOLDED_TERM_CACHE = 2_048;

    private static String buildSeparatedTldPattern() {
        String[] suffixes = {
                "ru", "ry", "com", "net", "org", "gg", "su", "xyz", "site", "shop", "online", "store",
                "club", "live", "me", "io", "mobi", "host", "tech", "website", "network", "dev", "pro",
                "fun", "top", "info", "biz", "app", "world", "space", "pw", "cc", "tk", "ml", "cf", "ga", "gq", "рф"
        };
        String separator = "[\\s._:/,-]*";
        StringBuilder pattern = new StringBuilder("(?:");
        for (int suffixIndex = 0; suffixIndex < suffixes.length; suffixIndex++) {
            if (suffixIndex > 0) {
                pattern.append('|');
            }
            String suffix = suffixes[suffixIndex];
            for (int characterIndex = 0; characterIndex < suffix.length(); characterIndex++) {
                if (characterIndex > 0) {
                    pattern.append(separator);
                }
                pattern.append(Pattern.quote(String.valueOf(suffix.charAt(characterIndex))));
            }
        }
        return pattern.append(')').toString();
    }

    private final ConcurrentMap<String, String> foldedTerms = new ConcurrentHashMap<>();

    public DetectionReason detect(String normalizedMessage,
                                  boolean blockIpAddresses,
                                  boolean blockLinks,
                                  boolean blockAdvertisementInvitations,
                                  Set<String> allowedHosts,
                                  Set<String> invitationTerms,
                                  Set<String> serverContextTerms,
                                  Set<String> blockedPhrases,
                                  MessageNormalizer normalizer) {
        DetectionMatch match = detectDetailed(
                normalizedMessage,
                blockIpAddresses,
                blockLinks,
                blockAdvertisementInvitations,
                allowedHosts,
                invitationTerms,
                serverContextTerms,
                blockedPhrases,
                normalizer
        );
        return match == null ? null : match.reason();
    }

    /**
     * Возвращает первую причину блокировки вместе с совпавшим фрагментом.
     * Все шаблоны скомпилированы один раз; без файлов, SQL, HTTP или Bukkit-вызовов.
     */
    public DetectionMatch detectDetailed(String normalizedMessage,
                                         boolean blockIpAddresses,
                                         boolean blockLinks,
                                         boolean blockAdvertisementInvitations,
                                         Set<String> allowedHosts,
                                         Set<String> invitationTerms,
                                         Set<String> serverContextTerms,
                                         Set<String> blockedPhrases,
                                         MessageNormalizer normalizer) {
        if (normalizedMessage == null || normalizedMessage.isBlank()) {
            return null;
        }

        String plainAddressText = normalizeAddressSeparators(normalizedMessage);
        boolean addressWasObfuscated = !plainAddressText.equals(normalizedMessage);
        if (blockIpAddresses) {
            String matchedIp = findIpMatch(plainAddressText);
            if (matchedIp != null) {
                return new DetectionMatch(DetectionReason.IP_ADDRESS, matchedIp);
            }
        }

        String matchedInvitation = null;
        String matchedServerContext = null;
        String foldedMessage;
        String foldedAddressText = normalizedMessage;
        if (blockLinks || blockAdvertisementInvitations || (blockedPhrases != null && !blockedPhrases.isEmpty())) {
            foldedMessage = normalizer.foldLookalikes(normalizedMessage);
            if (blockedPhrases != null && !blockedPhrases.isEmpty()) {
                String matchedBlocked = findMatchingFoldedTerm(foldedMessage, blockedPhrases, normalizer);
                if (matchedBlocked != null) {
                    return new DetectionMatch(DetectionReason.BLOCKED_PHRASE, matchedBlocked);
                }
            }
            if (blockLinks || blockAdvertisementInvitations) {
                matchedInvitation = findMatchingFoldedTerm(foldedMessage, invitationTerms, normalizer);
                matchedServerContext = findMatchingFoldedTerm(foldedMessage, serverContextTerms, normalizer);
                foldedAddressText = normalizeAddressSeparators(normalizer.foldAddressLookalikes(normalizedMessage));
            }
        }

        boolean hasInvitation = matchedInvitation != null;
        boolean hasServerContext = matchedServerContext != null;

        if (blockLinks) {
            Matcher domainMatcher = DOMAIN_PATTERN.matcher(plainAddressText);
            while (domainMatcher.find()) {
                String rawDomain = domainMatcher.group(1);
                String host = toAsciiHost(rawDomain);
                if (host == null || !isAllowed(host, allowedHosts)) {
                    DetectionReason reason = addressWasObfuscated
                            ? DetectionReason.OBFUSCATED_ADDRESS
                            : DetectionReason.LINK;
                    return new DetectionMatch(reason, host != null ? host : rawDomain);
                }
            }

            String separatedHost = findSeparatedHost(foldedAddressText, allowedHosts, hasInvitation);
            if (separatedHost != null) {
                return new DetectionMatch(DetectionReason.OBFUSCATED_ADDRESS, separatedHost);
            }

            String compactServerHost = findCompactHost(COMPACT_SERVER_HOST_PATTERN, foldedAddressText, allowedHosts);
            if (compactServerHost != null) {
                return new DetectionMatch(DetectionReason.OBFUSCATED_ADDRESS, compactServerHost);
            }

            if (hasInvitation && hasServerContext) {
                String compactDomain = findCompactHost(COMPACT_DOMAIN_PATTERN, foldedAddressText, allowedHosts);
                if (compactDomain != null) {
                    return new DetectionMatch(DetectionReason.OBFUSCATED_ADDRESS, compactDomain);
                }
            }

            String serviceHost = findCompactServiceAddress(
                    foldedAddressText, allowedHosts, hasInvitation || hasServerContext
            );
            if (serviceHost != null) {
                return new DetectionMatch(DetectionReason.OBFUSCATED_ADDRESS, serviceHost);
            }
        }

        if (blockAdvertisementInvitations && hasInvitation && hasServerContext) {
            return new DetectionMatch(
                    DetectionReason.ADVERTISEMENT_INVITATION,
                    matchedInvitation + " + " + matchedServerContext
            );
        }
        return null;
    }

    /** Одиночное короткое приглашение не блокируется: учитывается только само приглашение без продолжения фразы. */
    public boolean isStandaloneInvitation(String normalizedMessage,
                                          Set<String> invitationTerms,
                                          Set<String> serverContextTerms,
                                          MessageNormalizer normalizer) {
        if (normalizedMessage == null || normalizedMessage.length() > MAX_INVITATION_LENGTH
                || invitationTerms == null || invitationTerms.isEmpty()) {
            return false;
        }
        String foldedMessage = normalizer.foldLookalikes(normalizer.normalize(normalizedMessage.strip()));
        String compactMessage = compactAlphanumeric(foldedMessage);
        if (compactMessage.isEmpty()) {
            return false;
        }
        for (String term : invitationTerms) {
            if (term != null && !term.isBlank()
                    && compactMessage.equals(compactAlphanumeric(foldedTerm(term, normalizer)))) {
                return true;
            }
        }
        return false;
    }

    private String findIpMatch(String text) {
        Matcher ipv4 = IPV4_PATTERN.matcher(text);
        if (ipv4.find()) {
            return ipv4.group().trim();
        }
        Matcher ipv4Spaces = IPV4_WITH_SPACES_PATTERN.matcher(text);
        if (ipv4Spaces.find()) {
            return ipv4Spaces.group().trim();
        }
        Matcher ipv4Port = IPV4_WITH_GAME_PORT_PATTERN.matcher(text);
        if (ipv4Port.find()) {
            return ipv4Port.group().trim();
        }
        Matcher ipv6 = IPV6_CANDIDATE_PATTERN.matcher(text);
        while (ipv6.find()) {
            String candidate = ipv6.group();
            if (isValidIpv6Literal(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean isValidIpv6Literal(String candidate) {
        if (candidate.indexOf(':') < 0) {
            return false;
        }

        String addressPart = candidate;
        int embeddedIpv4Groups = 0;
        if (candidate.indexOf('.') >= 0) {
            int lastColon = candidate.lastIndexOf(':');
            if (lastColon < 0 || !isValidIpv4(candidate.substring(lastColon + 1))) {
                return false;
            }
            addressPart = candidate.substring(0, lastColon);
            embeddedIpv4Groups = 2;
        }

        int compression = addressPart.indexOf("::");
        if (compression >= 0 && addressPart.indexOf("::", compression + 2) >= 0) {
            return false;
        }

        String[] groups = addressPart.split(":", -1);
        int nonEmptyGroups = embeddedIpv4Groups;
        for (String group : groups) {
            if (group.isEmpty()) {
                continue;
            }
            if (group.length() > 4) {
                return false;
            }
            for (int i = 0; i < group.length(); i++) {
                if (Character.digit(group.charAt(i), 16) < 0) {
                    return false;
                }
            }
            nonEmptyGroups++;
        }
        return compression >= 0 ? nonEmptyGroups < 8 : nonEmptyGroups == 8;
    }

    private boolean isValidIpv4(String candidate) {
        String[] octets = candidate.split("\\.", -1);
        if (octets.length != 4) {
            return false;
        }
        for (String octet : octets) {
            if (octet.isEmpty() || octet.length() > 3) {
                return false;
            }
            try {
                if (Integer.parseInt(octet) > 255) {
                    return false;
                }
            } catch (NumberFormatException exception) {
                return false;
            }
        }
        return true;
    }

    private String findSeparatedHost(String message, Set<String> allowedHosts, boolean hasAddressContext) {
        Matcher matcher = SEPARATED_HOST_PATTERN.matcher(message);
        String found = extractSeparatedHost(matcher, allowedHosts, hasAddressContext, false, true);
        if (found != null) {
            return found;
        }
        matcher = SPLIT_CHARACTER_HOST_PATTERN.matcher(message);
        return extractSeparatedHost(matcher, allowedHosts, hasAddressContext, true, false);
    }

    private String extractSeparatedHost(Matcher matcher,
                                        Set<String> allowedHosts,
                                        boolean hasAddressContext,
                                        boolean compactHost,
                                        boolean hasPrefixGroup) {
        while (matcher.find()) {
            boolean hasExplicitPrefix = hasPrefixGroup && matcher.group(1) != null;
            if (!hasAddressContext && !hasExplicitPrefix) {
                continue;
            }
            String hostPart = compactHost ? compactAlphanumeric(matcher.group(1)) : matcher.group(2);
            String suffix = compactAlphanumeric(matcher.group(compactHost ? 2 : 3));
            String host = hostPart + "." + suffix;
            String ascii = toAsciiHost(host);
            if (!isAllowed(ascii, allowedHosts)) {
                return ascii != null ? ascii : host;
            }
        }
        return null;
    }

    private String compactAlphanumeric(String value) {
        StringBuilder compact = new StringBuilder(value.length());
        for (int offset = 0; offset < value.length(); ) {
            int codePoint = value.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isLetterOrDigit(codePoint)) {
                compact.appendCodePoint(codePoint);
            }
        }
        return compact.toString();
    }

    private String findCompactHost(Pattern pattern, String compactMessage, Set<String> allowedHosts) {
        Matcher matcher = pattern.matcher(compactMessage);
        while (matcher.find()) {
            String host = matcher.group(1) + "." + matcher.group(2);
            String ascii = toAsciiHost(host);
            if (!isAllowed(ascii, allowedHosts)) {
                return ascii != null ? ascii : host;
            }
        }
        return null;
    }

    private String findCompactServiceAddress(String compactMessage,
                                             Set<String> allowedHosts,
                                             boolean hasAdvertisementContext) {
        if (!hasAdvertisementContext) {
            return null;
        }
        Matcher matcher = COMPACT_SERVICE_ADDRESS_PATTERN.matcher(compactMessage);
        while (matcher.find()) {
            String token = matcher.group().toLowerCase(Locale.ROOT);
            String host = switch (token) {
                case "discordgg" -> "discord.gg";
                case "discordcom" -> "discord.com";
                case "telegramme" -> "telegram.me";
                case "telegramorg" -> "telegram.org";
                case "whatsappcom" -> "whatsapp.com";
                case "whatsappnet" -> "whatsapp.net";
                case "vkcom" -> "vk.com";
                case "tme" -> "t.me";
                default -> null;
            };
            if (host == null || !isAllowed(host, allowedHosts)) {
                return host != null ? host : token;
            }
        }
        return null;
    }

    private boolean matchesTermAtOffset(String message, String term, int startOffset) {
        int messageOffset = startOffset;
        int termOffset = 0;
        while (termOffset < term.length()) {
            int expected = term.codePointAt(termOffset);
            if (Character.isWhitespace(expected)) {
                int beforeWhitespace = messageOffset;
                while (messageOffset < message.length()) {
                    int actual = message.codePointAt(messageOffset);
                    if (!Character.isWhitespace(actual)) {
                        break;
                    }
                    messageOffset += Character.charCount(actual);
                }
                if (messageOffset == beforeWhitespace) {
                    return false;
                }
            } else {
                if (termOffset > 0 && !Character.isWhitespace(term.codePointBefore(termOffset))) {
                    while (messageOffset < message.length()) {
                        int actual = message.codePointAt(messageOffset);
                        if (Character.isLetterOrDigit(actual)) {
                            break;
                        }
                        messageOffset += Character.charCount(actual);
                    }
                }
                if (messageOffset >= message.length()
                        || message.codePointAt(messageOffset) != expected) {
                    return false;
                }
                messageOffset += Character.charCount(expected);
            }
            termOffset += Character.charCount(expected);
        }
        return messageOffset == message.length()
                || !Character.isLetterOrDigit(message.codePointAt(messageOffset));
    }

    private String foldedTerm(String term, MessageNormalizer normalizer) {
        String cached = foldedTerms.get(term);
        if (cached != null) {
            return cached;
        }
        String computed = normalizer.foldLookalikes(term);
        if (foldedTerms.size() < MAX_FOLDED_TERM_CACHE) {
            foldedTerms.putIfAbsent(term, computed);
        }
        return computed;
    }

    private String findMatchingFoldedTerm(String message, Set<String> terms, MessageNormalizer normalizer) {
        if (terms == null || terms.isEmpty()) {
            return null;
        }
        boolean checkSeparated = mayContainSeparatedTerm(message);
        for (String term : terms) {
            if (term == null || term.isBlank()) {
                continue;
            }
            String foldedTerm = foldedTerm(term, normalizer);
            if (containsWholeTerm(message, foldedTerm)
                    || (checkSeparated && containsSeparatedTerm(message, foldedTerm))) {
                return term;
            }
        }
        return null;
    }

    private boolean mayContainSeparatedTerm(String message) {
        int oneCharacterTokenRun = 0;
        int tokenLength = 0;
        for (int offset = 0; offset < message.length(); ) {
            int codePoint = message.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isLetterOrDigit(codePoint)) {
                tokenLength++;
                continue;
            }

            if (!Character.isWhitespace(codePoint)) {
                return true;
            }
            if (tokenLength > 0) {
                oneCharacterTokenRun = tokenLength == 1 ? oneCharacterTokenRun + 1 : 0;
                if (oneCharacterTokenRun >= 3) {
                    return true;
                }
                tokenLength = 0;
            }
        }
        if (tokenLength > 0) {
            oneCharacterTokenRun = tokenLength == 1 ? oneCharacterTokenRun + 1 : 0;
        }
        return oneCharacterTokenRun >= 3;
    }

    private boolean containsSeparatedTerm(String message, String term) {
        if (term.length() < 3 || term.length() > 48) {
            return false;
        }
        for (int start = 0; start < message.length(); ) {
            int firstCodePoint = message.codePointAt(start);
            boolean leftBoundary = start == 0
                    || !Character.isLetterOrDigit(message.codePointBefore(start));
            if (leftBoundary && matchesTermAtOffset(message, term, start)) {
                return true;
            }
            start += Character.charCount(firstCodePoint);
        }
        return false;
    }

    private boolean containsWholeTerm(String message, String term) {
        int fromIndex = 0;
        while (true) {
            int index = message.indexOf(term, fromIndex);
            if (index < 0) {
                return false;
            }
            int end = index + term.length();
            boolean leftBoundary = index == 0 || !Character.isLetterOrDigit(message.codePointBefore(index));
            boolean rightBoundary = end == message.length() || !Character.isLetterOrDigit(message.codePointAt(end));
            if (leftBoundary && rightBoundary) {
                return true;
            }
            fromIndex = index + 1;
        }
    }

    private String normalizeAddressSeparators(String message) {
        String normalized = DOT_WORD_PATTERN.matcher(message).replaceAll(".");
        return URL_PREFIX_PATTERN.matcher(normalized).replaceAll("https://");
    }

    private String toAsciiHost(String host) {
        try {
            return IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private boolean isAllowed(String host, Set<String> allowedHosts) {
        if (host == null || allowedHosts == null || allowedHosts.isEmpty()) {
            return false;
        }
        String candidate = host.toLowerCase(Locale.ROOT);
        if (allowedHosts.contains(candidate)) {
            return true;
        }

        int separator = candidate.indexOf('.');
        while (separator >= 0) {
            candidate = candidate.substring(separator + 1);
            if (allowedHosts.contains(candidate)) {
                return true;
            }
            separator = candidate.indexOf('.');
        }
        return false;
    }
}
