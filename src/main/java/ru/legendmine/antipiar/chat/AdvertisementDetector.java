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

    // В склеенном тексте используем более короткий список окончаний: он снижает ложные
    // срабатывания на обычных словах вроде «desktop» (desk.top) или «laptop» (lap.top).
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
    // Эти шаблоны проверяют отдельные слитные токены, а не весь текст без пробелов:
    // иначе фраза "join our discord gg" ошибочно превращалась бы в joinourdiscord.gg.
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

    // Термины из настроек не перекодируются повторно на каждом сообщении.
    private final ConcurrentMap<String, String> foldedTerms = new ConcurrentHashMap<>();

    /**
     * Возвращает первую причину блокировки. Все шаблоны скомпилированы один раз;
     * никаких файлов, SQL, HTTP или Bukkit-вызовов этот метод не выполняет.
     */
    public DetectionReason detect(String normalizedMessage,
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
        if (blockIpAddresses && (IPV4_PATTERN.matcher(plainAddressText).find()
                || IPV4_WITH_SPACES_PATTERN.matcher(plainAddressText).find()
                || containsIpv6Address(plainAddressText))) {
            return DetectionReason.IP_ADDRESS;
        }

        boolean hasInvitation = false;
        boolean hasServerContext = false;
        String foldedMessage = normalizedMessage;
        String foldedAddressText = normalizedMessage;
        if (blockLinks || blockAdvertisementInvitations || (blockedPhrases != null && !blockedPhrases.isEmpty())) {
            foldedMessage = normalizer.foldLookalikes(normalizedMessage);
            if (blockedPhrases != null && !blockedPhrases.isEmpty()
                    && containsAnyFoldedTerm(foldedMessage, blockedPhrases, normalizer)) {
                return DetectionReason.BLOCKED_PHRASE;
            }
            if (blockLinks || blockAdvertisementInvitations) {
                hasInvitation = containsAnyFoldedTerm(foldedMessage, invitationTerms, normalizer);
                hasServerContext = containsAnyFoldedTerm(foldedMessage, serverContextTerms, normalizer);
                foldedAddressText = normalizeAddressSeparators(normalizer.foldAddressLookalikes(normalizedMessage));
            }
        }

        if (blockLinks) {
            // Сначала проверяем исходный Unicode-домен, чтобы корректно учитывать IDN/whitelist.
            Matcher domainMatcher = DOMAIN_PATTERN.matcher(plainAddressText);
            while (domainMatcher.find()) {
                String host = toAsciiHost(domainMatcher.group(1));
                if (host == null || !isAllowed(host, allowedHosts)) {
                    return addressWasObfuscated
                            ? DetectionReason.OBFUSCATED_ADDRESS
                            : DetectionReason.LINK;
                }
            }

            // Одного явного призыва достаточно, если рядом адресоподобный токен с известной зоной.
            boolean hasAdvertisementSignal = hasInvitation;
            if (containsSeparatedHost(foldedAddressText, allowedHosts, hasAdvertisementSignal)) {
                return DetectionReason.OBFUSCATED_ADDRESS;
            }

            if (containsCompactServerHost(foldedAddressText, allowedHosts)
                    || (hasAdvertisementSignal && hasServerContext
                    && containsCompactDomain(foldedAddressText, allowedHosts))
                    || containsCompactServiceAddress(foldedAddressText, allowedHosts,
                    hasInvitation || hasServerContext)) {
                return DetectionReason.OBFUSCATED_ADDRESS;
            }
        }

        if (blockAdvertisementInvitations && hasInvitation && hasServerContext) {
            return DetectionReason.ADVERTISEMENT_INVITATION;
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

    private boolean containsIpv6Address(String message) {
        Matcher matcher = IPV6_CANDIDATE_PATTERN.matcher(message);
        while (matcher.find()) {
            if (isValidIpv6Literal(matcher.group())) {
                return true;
            }
        }
        return false;
    }

    /** Локальная проверка IPv6, включая IPv4-mapped форму; DNS и InetAddress не используются. */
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

    private boolean containsSeparatedHost(String message, Set<String> allowedHosts, boolean hasAddressContext) {
        Matcher matcher = SEPARATED_HOST_PATTERN.matcher(message);
        if (containsSeparatedHost(matcher, allowedHosts, hasAddressContext, false, true)) {
            return true;
        }
        // Вариант m c n e x u z r u распознаётся отдельно: все символы домена должны быть
        // разделены, поэтому обычные фразы вроде "join our discord gg" не склеиваются в домен.
        matcher = SPLIT_CHARACTER_HOST_PATTERN.matcher(message);
        return containsSeparatedHost(matcher, allowedHosts, hasAddressContext, true, false);
    }

    private boolean containsSeparatedHost(Matcher matcher,
                                          Set<String> allowedHosts,
                                          boolean hasAddressContext,
                                          boolean compactHost,
                                          boolean hasPrefixGroup) {
        while (matcher.find()) {
            boolean hasExplicitPrefix = hasPrefixGroup && matcher.group(1) != null;
            if (!hasAddressContext && !hasExplicitPrefix) {
                continue;
            }
            String hostPart = compactHost ? compactHostToken(matcher.group(1)) : matcher.group(2);
            String suffix = compactHostToken(matcher.group(compactHost ? 2 : 3));
            String host = hostPart + "." + suffix;
            if (!isAllowed(toAsciiHost(host), allowedHosts)) {
                return true;
            }
        }
        return false;
    }

    private String compactHostToken(String value) {
        return compactAlphanumeric(value);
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

    private boolean containsCompactServerHost(String compactMessage, Set<String> allowedHosts) {
        Matcher matcher = COMPACT_SERVER_HOST_PATTERN.matcher(compactMessage);
        while (matcher.find()) {
            String host = matcher.group(1) + "." + matcher.group(2);
            if (!isAllowed(toAsciiHost(host), allowedHosts)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsCompactDomain(String compactMessage, Set<String> allowedHosts) {
        Matcher matcher = COMPACT_DOMAIN_PATTERN.matcher(compactMessage);
        while (matcher.find()) {
            String host = matcher.group(1) + "." + matcher.group(2);
            if (!isAllowed(toAsciiHost(host), allowedHosts)) {
                return true;
            }
        }
        return false;
    }

    /** Обфусцированные адреса популярных сервисов; whitelist применяется и к ним. */
    private boolean containsCompactServiceAddress(String compactMessage,
                                                  Set<String> allowedHosts,
                                                  boolean hasAdvertisementContext) {
        if (!hasAdvertisementContext) {
            return false;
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
                return true;
            }
        }
        return false;
    }

    /** Сопоставляет фразу с разделителями между символами, сохраняя границы слов. */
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
        if (foldedTerms.size() > 512) {
            foldedTerms.clear();
        }
        return foldedTerms.computeIfAbsent(term, normalizer::foldLookalikes);
    }

    private boolean containsAnyFoldedTerm(String message, Set<String> terms, MessageNormalizer normalizer) {
        if (terms == null || terms.isEmpty()) {
            return false;
        }
        // В обычном тексте не запускаем вложенный поиск по разделителям для каждого термина.
        // Он нужен только при пунктуационной маскировке или цепочке односимвольных токенов.
        boolean checkSeparated = mayContainSeparatedTerm(message);
        for (String term : terms) {
            if (term == null || term.isBlank()) {
                continue;
            }
            String foldedTerm = foldedTerm(term, normalizer);
            if (containsWholeTerm(message, foldedTerm)
                    || (checkSeparated && containsSeparatedTerm(message, foldedTerm))) {
                return true;
            }
        }
        return false;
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

    /** Распознаёт разделители и внутри составных фраз, не пересекая границы слов. */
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

        // Поддомены разрешаются только по границе DNS-метки: notexample.com не станет example.com.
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
