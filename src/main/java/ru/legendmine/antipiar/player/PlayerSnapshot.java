package ru.legendmine.antipiar.player;

/** Снимок данных игрока, который можно безопасно читать из асинхронного обработчика чата. */
public record PlayerSnapshot(
        String name,
        boolean bypassAll,
        boolean bypassDelay,
        boolean receiveAlerts
) {
}
