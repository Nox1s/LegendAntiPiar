package ru.legendmine.antipiar.api;

/** Тип канала или игровой поверхности, в которой проверяется текст. */
public enum ChannelType {
    PUBLIC_CHAT("Публичный чат"),
    PRIVATE_MESSAGE("Личные сообщения"),
    CHANNEL_CHAT("Канал чата"),
    CLAN_CHAT("Клановый чат"),
    COMMAND("Команда"),
    SIGN("Табличка"),
    BOOK("Книга"),
    ITEM_RENAME("Наковальня"),
    CUSTOM("Пользовательский канал");

    private final String defaultDisplayName;

    ChannelType(String defaultDisplayName) {
        this.defaultDisplayName = defaultDisplayName;
    }

    public String defaultDisplayName() {
        return defaultDisplayName;
    }
}
