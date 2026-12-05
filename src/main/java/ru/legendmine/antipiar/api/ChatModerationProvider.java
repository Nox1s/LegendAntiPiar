package ru.legendmine.antipiar.api;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Objects;
import java.util.Optional;

/** Утилита для получения API LegendAntiPiar без прямой зависимости от его main-класса. */
public final class ChatModerationProvider {

    private ChatModerationProvider() {
    }

    /**
     * Ищет зарегистрированный сервис модерации через глобальный ServicesManager.
     * Безопасно использовать при softdepend после включения LegendAntiPiar.
     */
    public static Optional<ChatModerationService> get() {
        if (Bukkit.getServer() == null) {
            return Optional.empty();
        }
        RegisteredServiceProvider<ChatModerationService> registration =
                Bukkit.getServicesManager().getRegistration(ChatModerationService.class);
        return registration == null
                ? Optional.empty()
                : Optional.ofNullable(registration.getProvider());
    }

    /**
     * Ищет зарегистрированный сервис модерации через экземпляр плагина.
     *
     * @param plugin плагин, из которого выполняется поиск сервиса
     * @return сервис, если LegendAntiPiar установлен и включён
     */
    public static Optional<ChatModerationService> find(Plugin plugin) {
        Objects.requireNonNull(plugin, "plugin");
        RegisteredServiceProvider<ChatModerationService> registration =
                plugin.getServer().getServicesManager().getRegistration(ChatModerationService.class);
        return registration == null
                ? Optional.empty()
                : Optional.ofNullable(registration.getProvider());
    }
}
