package ru.legendmine.antipiar.censor;

import ru.legendmine.antipiar.chat.MessageNormalizer;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Быстрая префиксная проверка отдельных слов на базе неизменяемого Trie по кодовым точкам.
 * Время проверки слова — O(длина_слова), не зависит от количества записей в словаре.
 */
public final class CensorWordMatcher {

    private static final Pattern WORD_PATTERN = Pattern.compile("[\\p{L}\\p{N}_]+", Pattern.UNICODE_CHARACTER_CLASS);

    private final MessageNormalizer normalizer = new MessageNormalizer();
    private final TrieNode root;
    private final boolean empty;

    public CensorWordMatcher(Set<String> configuredWords) {
        TrieNode trieRoot = new TrieNode();
        boolean hasWords = false;
        if (configuredWords != null) {
            for (String word : configuredWords) {
                if (word == null || word.isBlank()) {
                    continue;
                }
                String normalized = normalizer.foldLookalikes(normalizer.normalize(word.trim()));
                if (!normalized.isBlank()) {
                    insert(trieRoot, normalized);
                    hasWords = true;
                }
            }
        }
        this.root = trieRoot;
        this.empty = !hasWords;
    }

    public boolean isEmpty() {
        return empty;
    }

    public boolean matches(String rawWord) {
        if (empty || rawWord == null || rawWord.isEmpty()) {
            return false;
        }
        String normalized = normalizer.foldLookalikes(normalizer.normalize(rawWord));
        if (normalized.isEmpty()) {
            return false;
        }

        TrieNode cursor = root;
        for (int offset = 0; offset < normalized.length(); ) {
            int codePoint = normalized.codePointAt(offset);
            offset += Character.charCount(codePoint);
            cursor = cursor.next(codePoint);
            if (cursor == null) {
                return false;
            }
            if (cursor.terminal) {
                return true;
            }
        }
        return cursor.terminal;
    }

    public String censorPlainText(String message, String replacement) {
        if (empty || message == null || message.isEmpty()) {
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

    private static void insert(TrieNode root, String word) {
        TrieNode cursor = root;
        for (int offset = 0; offset < word.length(); ) {
            int codePoint = word.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (cursor.terminal) {
                // Более короткий префикс уже покрывает все длинные словоформы.
                return;
            }
            cursor = cursor.children.computeIfAbsent(codePoint, ignored -> new TrieNode());
        }
        cursor.terminal = true;
        cursor.children.clear();
    }

    private static final class TrieNode {
        private final Map<Integer, TrieNode> children = new HashMap<>(4);
        private boolean terminal;

        private TrieNode next(int codePoint) {
            return children.get(codePoint);
        }
    }
}
