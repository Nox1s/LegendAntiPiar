package ru.legendmine.antipiar.alert;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Хранит персональное отключение алертов (/lap alerts) в PersistentDataContainer игрока.
 * По умолчанию уведомления включены для всех администраторов с соответствующим правом.
 */
public final class AlertPreferenceStore {

    private final NamespacedKey key;
    private final Set<UUID> mutedAdmins = ConcurrentHashMap.newKeySet();

    public AlertPreferenceStore(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "alerts_muted");
    }

    /** Вызывается в синхронном PlayerJoinEvent. */
    public void load(Player player) {
        Byte value = player.getPersistentDataContainer().get(key, PersistentDataType.BYTE);
        UUID playerId = player.getUniqueId();
        if (value != null && value == (byte) 1) {
            mutedAdmins.add(playerId);
        } else {
            mutedAdmins.remove(playerId);
        }
    }

    /**
     * Переключает получение оповещений для игрока на основном потоке.
     *
     * @return true, если оповещения теперь включены; false, если отключены.
     */
    public boolean toggle(Player player) {
        UUID playerId = player.getUniqueId();
        if (mutedAdmins.contains(playerId)) {
            player.getPersistentDataContainer().remove(key);
            mutedAdmins.remove(playerId);
            return true;
        }
        player.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        mutedAdmins.add(playerId);
        return false;
    }

    public boolean isMuted(UUID playerId) {
        return mutedAdmins.contains(playerId);
    }

    public void unload(UUID playerId) {
        mutedAdmins.remove(playerId);
    }

    public void clear() {
        mutedAdmins.clear();
    }
}
