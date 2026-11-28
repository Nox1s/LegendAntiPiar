package ru.legendmine.antipiar.censor;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Кэширует выбор игрока для async-рендерера и хранит настройку в PersistentDataContainer игрока. */
public final class CensorPreferenceStore {

    private final NamespacedKey key;
    private final Set<UUID> enabledPlayers = ConcurrentHashMap.newKeySet();

    public CensorPreferenceStore(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "personal_censor_enabled");
    }

    /** Вызывается только в синхронном PlayerJoinEvent. */
    public void load(Player player) {
        Byte value = player.getPersistentDataContainer().get(key, PersistentDataType.BYTE);
        UUID playerId = player.getUniqueId();
        if (value != null && value == (byte) 1) {
            enabledPlayers.add(playerId);
        } else {
            enabledPlayers.remove(playerId);
        }
    }

    /** Вызывается только командой на основном потоке. Состояние переживает перезаход игрока. */
    public boolean toggle(Player player) {
        UUID playerId = player.getUniqueId();
        if (enabledPlayers.contains(playerId)) {
            player.getPersistentDataContainer().remove(key);
            enabledPlayers.remove(playerId);
            return false;
        }
        player.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        enabledPlayers.add(playerId);
        return true;
    }

    /** Потокобезопасная операция для ChatRenderer. */
    public boolean isEnabled(UUID playerId) {
        return enabledPlayers.contains(playerId);
    }

    /** Убирает только runtime-кэш; PersistentDataContainer игрока не затрагивается. */
    public void unload(UUID playerId) {
        enabledPlayers.remove(playerId);
    }

    public void clear() {
        enabledPlayers.clear();
    }
}
