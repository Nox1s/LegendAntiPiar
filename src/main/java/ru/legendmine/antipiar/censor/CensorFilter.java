package ru.legendmine.antipiar.censor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/** Персональная цензура: меняет только компонент, подготовленный для конкретного получателя. */
public final class CensorFilter {

    private static final Pattern WORD_PATTERN = Pattern.compile("[\\p{L}\\p{N}_]+", Pattern.UNICODE_CHARACTER_CLASS);

    private final AtomicReference<Snapshot> current = new AtomicReference<>(
            new Snapshot(new CensorWordMatcher(Set.of()), "***", null)
    );

    /** Вызывается при старте и /lap reload; регулярное выражение для слов компилируется заранее. */
    public void configure(Set<String> configuredWords, String replacement) {
        CensorWordMatcher matcher = new CensorWordMatcher(configuredWords);
        String safeReplacement = replacement == null || replacement.isEmpty() ? "***" : replacement;
        TextReplacementConfig replacementConfig = matcher.isEmpty()
                ? null
                : TextReplacementConfig.builder()
                .match(WORD_PATTERN)
                .replacement((match, builder) -> {
                    if (matcher.matches(match.group())) {
                        return builder.content(safeReplacement);
                    }
                    // В Adventure null означает удалить совпавший текст, а не оставить его как есть.
                    // Builder уже содержит исходное слово и сохраняет его стиль.
                    return builder;
                })
                .build();
        current.set(new Snapshot(matcher, safeReplacement, replacementConfig));
    }

    public Component censor(Component message) {
        TextReplacementConfig config = current.get().replacementConfig();
        return config == null ? message : message.replaceText(config);
    }

    public String censorPlainText(String message) {
        Snapshot snapshot = current.get();
        return snapshot.matcher().censorPlainText(message, snapshot.replacement());
    }

    private record Snapshot(CensorWordMatcher matcher, String replacement,
                            TextReplacementConfig replacementConfig) {
    }
}
