package ru.legendmine.antipiar.api;

import net.kyori.adventure.text.Component;

import java.util.Objects;
import java.util.Optional;

/**
 * Неизменяемый результат проверки текста.
 * Содержит флаг разрешения, причину, совпавший фрагмент, готовый компонент отказа и время проверки.
 */
public record ModerationResult(
        boolean allowed,
        ModerationReason reason,
        String matchedFragment,
        Component denialMessage,
        boolean bypassed,
        long durationNanos
) {

    public ModerationResult {
        reason = Objects.requireNonNull(reason, "reason");
        if (allowed && reason != ModerationReason.NONE) {
            throw new IllegalArgumentException("Разрешённое сообщение не может иметь причину блокировки");
        }
        if (!allowed && reason == ModerationReason.NONE) {
            throw new IllegalArgumentException("Для заблокированного сообщения требуется причина");
        }
        if (!allowed && bypassed) {
            throw new IllegalArgumentException("Заблокированное сообщение не может быть помечено как bypassed");
        }
        durationNanos = Math.max(0L, durationNanos);
    }

    /** Обратно совместимый конструктор для базовых проверок. */
    public ModerationResult(boolean allowed, ModerationReason reason) {
        this(allowed, reason, null, null, false, 0L);
    }

    public static ModerationResult pass() {
        return new ModerationResult(true, ModerationReason.NONE, null, null, false, 0L);
    }

    public static ModerationResult pass(long durationNanos) {
        return new ModerationResult(true, ModerationReason.NONE, null, null, false, durationNanos);
    }

    public static ModerationResult bypassed(long durationNanos) {
        return new ModerationResult(true, ModerationReason.NONE, null, null, true, durationNanos);
    }

    public static ModerationResult blocked(ModerationReason reason) {
        if (reason == ModerationReason.NONE) {
            throw new IllegalArgumentException("reason must not be NONE");
        }
        return new ModerationResult(false, reason, null, null, false, 0L);
    }

    public static ModerationResult blocked(ModerationReason reason,
                                           String matchedFragment,
                                           Component denialMessage,
                                           long durationNanos) {
        if (reason == ModerationReason.NONE) {
            throw new IllegalArgumentException("reason must not be NONE");
        }
        return new ModerationResult(false, reason, matchedFragment, denialMessage, false, durationNanos);
    }

    public boolean isBlocked() {
        return !allowed;
    }

    public Optional<String> matchedFragmentOptional() {
        return matchedFragment == null || matchedFragment.isBlank()
                ? Optional.empty()
                : Optional.of(matchedFragment);
    }

    public Optional<Component> denialMessageOptional() {
        return Optional.ofNullable(denialMessage);
    }
}
