package ru.legendmine.antipiar.api;

import java.util.Objects;

/** Неизменяемый результат проверки сообщения. */
public record ModerationResult(boolean allowed, ModerationReason reason) {

    public ModerationResult {
        reason = Objects.requireNonNull(reason, "reason");
        if (allowed && reason != ModerationReason.NONE) {
            throw new IllegalArgumentException("Разрешённое сообщение не может иметь причину блокировки");
        }
        if (!allowed && reason == ModerationReason.NONE) {
            throw new IllegalArgumentException("Для заблокированного сообщения требуется причина");
        }
    }

    public static ModerationResult pass() {
        return new ModerationResult(true, ModerationReason.NONE);
    }

    public static ModerationResult blocked(ModerationReason reason) {
        if (reason == ModerationReason.NONE) {
            throw new IllegalArgumentException("reason must not be NONE");
        }
        return new ModerationResult(false, reason);
    }
}
