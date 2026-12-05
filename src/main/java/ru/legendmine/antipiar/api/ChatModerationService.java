package ru.legendmine.antipiar.api;

import net.kyori.adventure.text.Component;

import java.util.UUID;

/**
 * Публичный API LegendAntiPiar для сторонних плагинов чата, кланов, тикетов и GUI.
 *
 * <p>Получается через {@link ChatModerationProvider#get()} или Bukkit ServicesManager.
 * Все методы потокобезопасны и не выполняют блокирующих SQL/сетевых запросов.
 * Проверка выполняется синхронно и рассчитана на вызов в hot-path чата.</p>
 */
public interface ChatModerationService {

    /**
     * Проверяет сообщение публичного чата со стандартным контекстом {@link ModerationContext#publicChat()}.
     */
    ModerationResult moderate(UUID senderId, String senderName, String plainMessage);

    /**
     * Гибкая проверка сообщения с настраиваемым {@link ModerationContext}
     * (пользовательские каналы, кланы, ЛС, таблички, книги, отключение алертов/БД и т.д.).
     */
    ModerationResult moderate(UUID senderId, String senderName, String plainMessage, ModerationContext context);

    /**
     * Чистая проверка текста без привязки к игроку и без побочных эффектов
     * (не изменяет трекер приглашений, не пишет в SQLite, не отправляет уведомления и алерты).
     * Подходит для превью, проверки названий кланов, варпов, префиксов и форм.
     */
    ModerationResult inspect(String plainMessage);

    /**
     * Персонально цензурирует компонент для указанного получателя.
     * Если у получателя выключен /cenzyr или функция отключена в конфиге,
     * исходный компонент возвращается без изменений.
     */
    Component censorFor(UUID viewerId, Component message);

    /** Персонально цензурирует обычный текст для указанного получателя. */
    String censorFor(UUID viewerId, String message);

    /** Принудительно цензурирует Adventure-компонент по словарю сервера независимо от настроек получателя. */
    Component censorComponent(Component message);

    /** Принудительно цензурирует строку по словарю сервера независимо от настроек получателя. */
    String censorText(String message);

    /** Возвращает, включена ли цензура конкретному получателю с учётом глобального конфига. */
    boolean isCensorshipEnabled(UUID viewerId);

    /** Проверяет наличие закэшированного права полного обхода фильтра у онлайн-игрока. */
    boolean isBypassed(UUID playerId);

    /** Проверяет, действует ли сейчас ограничение чата для нового аккаунта. */
    boolean isNewPlayerRestricted(UUID playerId);

    /** Проверяет, получает ли онлайн-администратор уведомления о риске пиара (с учётом /lap alerts). */
    boolean areAlertsEnabledFor(UUID adminId);
}
