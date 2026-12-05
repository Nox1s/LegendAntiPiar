package ru.legendmine.antipiar.chat;

import java.util.Objects;

/** Результат локального детектора с причиной и совпавшим фрагментом (домен, IP, фраза). */
public record DetectionMatch(
        DetectionReason reason,
        String matchedFragment
) {
    public DetectionMatch {
        Objects.requireNonNull(reason, "reason");
        matchedFragment = matchedFragment == null ? "" : matchedFragment.trim();
    }
}
