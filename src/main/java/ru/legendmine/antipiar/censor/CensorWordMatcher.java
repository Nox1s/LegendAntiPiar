package ru.legendmine.antipiar.censor;

import ru.legendmine.antipiar.chat.MessageNormalizer;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Чистая проверка отдельных слов; не зависит от Bukkit или Adventure API. */
public final class CensorWordMatcher {

    private static final Pattern WORD_PATTERN = Pattern.compile("[\\p{L}\\p{N}_]+", Pattern.UNICODE_CHARACTER_CLASS);

    private final MessageNormalizer normalizer = new MessageNormalizer();
    private final Set<String> normalizedWords;

    public CensorWordMatcher(Set<String> configuredWords) {
        Set<String> words = new LinkedHashSet<>();
        if (configuredWords != null) {
            for (String word : configuredWords) {
                if (word == null || word.isBlank()) {
                    continue;
                }
                String normalized = normalizer.foldLookalikes(normalizer.normalize(word.trim()));
                if (!normalized.isBlank()) {
                    words.add(normalized);
                }
            }
        }
        this.normalizedWords = Set.copyOf(words);
    }

    public boolean isEmpty() {
        return normalizedWords.isEmpty();
    }

    public boolean matches(String rawWord) {
        String normalized = normalizer.foldLookalikes(normalizer.normalize(rawWord));
        if (normalized.isEmpty()) {
            return false;
        }
        for (String badWord : normalizedWords) {
            if (normalized.startsWith(badWord)) {
                return true;
            }
        }
        return false;
    }

    public String censorPlainText(String message, String replacement) {
        if (message == null || message.isEmpty() || normalizedWords.isEmpty()) {
            return message;
        }

        Matcher matcher = WORD_PATTERN.matcher(message);
        StringBuilder result = new StringBuilder(message.length());
        int previousEnd = 0;
        while (matcher.find()) {
            result.append(message, previousEnd, matcher.start());
            result.append(matches(matcher.group()) ? replacement : matcher.group());
            previousEnd = matcher.end();
        }
        return result.append(message, previousEnd, message.length()).toString();
    }
}
