package ru.legendmine.antipiar.api;

import net.kyori.adventure.text.Component;

import java.util.UUID;

/**
 * Публичный API LegendAntiPiar для сторонних плагинов чата.
 *
 * <p>Получается через Bukkit ServicesManager / {@link ChatModerationProvider}.
 * Все методы потокобезопасны и не выполняют SQL/сетевых запросов или ожидания потоков.
 * Проверка выполняется синхронно и рассчитана на вызов в hot-path чата.</p>
 */
public interface ChatModerationService {

    /**
     * Проверяет обычный текст до его отправки получателям.
     * Вызывать один раз на сообщение из собственного обработчика чата.
     * Не вызывайте этот метод повторно для стандартных Paper/Bukkit chat events:
     * они уже проверяются автоматически.
     *
     * @param senderId UUID автора сообщения
     * @param senderName имя автора для журнала инцидентов; допускается null (будет взято из snapshot-кэша)
     * @param plainMessage текст без форматирования (уже после извлечения текста из MiniMessage/Component)
     * @return решение фильтра; при allowed=false сообщение не следует отправлять
     */
    ModerationResult moderate(UUID senderId, String senderName, String plainMessage);

    /**
     * Персонально цензурирует компонент для указанного получателя.
     * Вызывать после форматирования сообщения и отдельно для каждого получателя.
     * Если у получателя выключен /cenzyr или функция отключена в конфиге,
     * исходный компонент возвращается без изменений.
     */
    Component censorFor(UUID viewerId, Component message);

    /** Персонально цензурирует обычный текст для указанного получателя. */
    String censorFor(UUID viewerId, String message);

    /** Возвращает, включена ли цензура конкретному получателю с учётом глобального конфига. */
    boolean isCensorshipEnabled(UUID viewerId);
}
