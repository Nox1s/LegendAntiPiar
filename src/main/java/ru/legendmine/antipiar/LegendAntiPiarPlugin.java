package ru.legendmine.antipiar;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import ru.legendmine.antipiar.alert.AlertDispatcher;
import ru.legendmine.antipiar.alert.AlertPreferenceStore;
import ru.legendmine.antipiar.api.ChatModerationService;
import ru.legendmine.antipiar.api.internal.DefaultChatModerationService;
import ru.legendmine.antipiar.censor.CensorFilter;
import ru.legendmine.antipiar.censor.CensorPreferenceStore;
import ru.legendmine.antipiar.chat.AdvertisementDetector;
import ru.legendmine.antipiar.chat.ChatDeduplicator;
import ru.legendmine.antipiar.chat.ChatListener;
import ru.legendmine.antipiar.chat.MessageNormalizer;
import ru.legendmine.antipiar.chat.PrivateMessageListener;
import ru.legendmine.antipiar.chat.RepeatedInvitationTracker;
import ru.legendmine.antipiar.chat.SurfaceModerationListener;
import ru.legendmine.antipiar.command.AntiPiarCommand;
import ru.legendmine.antipiar.command.CensorshipCommand;
import ru.legendmine.antipiar.config.PluginSettings;
import ru.legendmine.antipiar.language.LanguageManager;
import ru.legendmine.antipiar.metrics.PluginStatistics;
import ru.legendmine.antipiar.player.PlayerLifecycleListener;
import ru.legendmine.antipiar.player.PlayerStateCache;
import ru.legendmine.antipiar.storage.AsyncSqliteStorage;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

public final class LegendAntiPiarPlugin extends JavaPlugin {

    private final AtomicReference<PluginSettings> settings = new AtomicReference<>();
    private final PlayerStateCache playerStateCache = new PlayerStateCache();
    private final PluginStatistics statistics = new PluginStatistics();

    private LanguageManager language;
    private AsyncSqliteStorage storage;
    private ChatListener chatListener;
    private DefaultChatModerationService moderationService;
    private RepeatedInvitationTracker invitationTracker;
    private ChatDeduplicator chatDeduplicator;
    private CensorFilter censorFilter;
    private CensorPreferenceStore censorPreferences;
    private AlertPreferenceStore alertPreferences;
    private AlertDispatcher alertDispatcher;
    private BukkitTask cleanupTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        mergeDefaultConfig();
        reloadConfig();
        language = new LanguageManager(this);
        language.load();
        settings.set(PluginSettings.from(getConfig(), loadRules()));
        censorFilter = new CensorFilter();
        censorFilter.configure(settings().censorWords(), settings().censorReplacement());
        censorPreferences = new CensorPreferenceStore(this);
        alertPreferences = new AlertPreferenceStore(this);
        invitationTracker = new RepeatedInvitationTracker(
                settings().repeatedInvitationThreshold(), settings().repeatedInvitationWindowMillis()
        );
        chatDeduplicator = new ChatDeduplicator();

        storage = new AsyncSqliteStorage(
                getLogger(), getDataFolder().toPath().resolve("data.db"), settings().retentionDays()
        );
        storage.start();

        alertDispatcher = new AlertDispatcher(
                this, settings, playerStateCache, alertPreferences, language
        );

        getServer().getPluginManager().registerEvents(
                new PlayerLifecycleListener(this, playerStateCache, invitationTracker, censorPreferences, alertPreferences),
                this
        );
        AdvertisementDetector advertisementDetector = new AdvertisementDetector();
        MessageNormalizer messageNormalizer = new MessageNormalizer();
        moderationService = new DefaultChatModerationService(
                this,
                settings,
                playerStateCache,
                advertisementDetector,
                messageNormalizer,
                invitationTracker,
                chatDeduplicator,
                storage,
                statistics,
                language,
                censorPreferences,
                alertPreferences,
                censorFilter,
                alertDispatcher
        );
        getServer().getServicesManager().register(
                ChatModerationService.class, moderationService, this, ServicePriority.Highest
        );
        chatListener = new ChatListener(moderationService, settings);
        getServer().getPluginManager().registerEvents(chatListener, this);
        getServer().getPluginManager().registerEvents(
                new PrivateMessageListener(settings, moderationService), this
        );
        getServer().getPluginManager().registerEvents(
                new SurfaceModerationListener(settings, moderationService), this
        );

        // Поддерживает случаи загрузки плагина при уже подключённых игроках (PlugMan и аналоги).
        for (Player player : getServer().getOnlinePlayers()) {
            playerStateCache.onJoin(player, settings());
            censorPreferences.load(player);
            alertPreferences.load(player);
        }

        AntiPiarCommand command = new AntiPiarCommand(this);
        if (getCommand("lap") == null) {
            throw new IllegalStateException("Команда 'lap' отсутствует в plugin.yml");
        }
        getCommand("lap").setExecutor(command);
        getCommand("lap").setTabCompleter(command);

        if (getCommand("cenzyr") == null) {
            throw new IllegalStateException("Команда 'cenzyr' отсутствует в plugin.yml");
        }
        getCommand("cenzyr").setExecutor(new CensorshipCommand(this));

        cleanupTask = getServer().getScheduler().runTaskTimer(
                this, () -> {
                    playerStateCache.cleanupExpiredRestrictions();
                    if (invitationTracker != null) {
                        invitationTracker.cleanup(System.nanoTime());
                    }
                    if (moderationService != null) {
                        moderationService.cleanupNotificationCache();
                    }
                    if (alertDispatcher != null) {
                        alertDispatcher.cleanup();
                    }
                }, 1_200L, 1_200L
        );

        getLogger().info("LegendAntiPiar v" + getPluginMeta().getVersion()
                + " включён (режим перехвата поверх всех чат-плагинов активен).");
    }

    @Override
    public void onDisable() {
        if (cleanupTask != null) {
            cleanupTask.cancel();
            cleanupTask = null;
        }
        getServer().getServicesManager().unregisterAll(this);
        playerStateCache.clear();
        if (censorPreferences != null) {
            censorPreferences.clear();
            censorPreferences = null;
        }
        if (alertPreferences != null) {
            alertPreferences.clear();
            alertPreferences = null;
        }
        if (alertDispatcher != null) {
            alertDispatcher.close();
            alertDispatcher = null;
        }
        if (invitationTracker != null) {
            invitationTracker.clear();
            invitationTracker = null;
        }
        if (chatDeduplicator != null) {
            chatDeduplicator.clear();
            chatDeduplicator = null;
        }
        if (chatListener != null) {
            chatListener = null;
        }
        if (moderationService != null) {
            moderationService.clear();
            moderationService = null;
        }
        if (storage != null) {
            storage.close();
        }
    }

    private void mergeDefaultConfig() {
        File configFile = new File(getDataFolder(), "config.yml");
        YamlConfiguration target = YamlConfiguration.loadConfiguration(configFile);
        try (InputStream resource = getResource("config.yml")) {
            if (resource == null) {
                return;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(resource, StandardCharsets.UTF_8)
            );
            boolean changed = false;
            for (String path : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(path) || target.contains(path)) {
                    continue;
                }
                Object defaultValue = defaults.get(path);
                if (defaultValue != null) {
                    target.set(path, defaultValue);
                    changed = true;
                }
            }
            if (changed) {
                target.save(configFile);
                getLogger().info("В config.yml добавлены новые параметры; существующие настройки сохранены.");
            }
        } catch (IOException exception) {
            getLogger().warning("Не удалось обновить стандартные параметры config.yml: " + exception.getMessage());
        }
    }

    private YamlConfiguration loadRules() {
        File rulesFile = new File(getDataFolder(), "rules.yml");
        if (!rulesFile.exists()) {
            saveResource("rules.yml", false);
        }

        YamlConfiguration rules = YamlConfiguration.loadConfiguration(rulesFile);
        try (InputStream resource = getResource("rules.yml")) {
            if (resource == null) {
                return rules;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(resource, StandardCharsets.UTF_8)
            );
            boolean changed = mergeDefaultTerms(rules, defaults, "invitation-terms");
            changed |= mergeDefaultTerms(rules, defaults, "server-context-terms");
            changed |= mergeDefaultTerms(rules, defaults, "blocked-phrases");
            if (!rules.contains("censor-words")) {
                changed |= mergeDefaultTerms(rules, defaults, "censor-words");
            }
            if (changed) {
                rules.save(rulesFile);
                getLogger().info("В rules.yml добавлены новые стандартные правила; пользовательские записи сохранены.");
            }
        } catch (IOException exception) {
            getLogger().warning("Не удалось обновить стандартные правила в rules.yml: " + exception.getMessage());
        }
        return rules;
    }

    private boolean mergeDefaultTerms(YamlConfiguration target,
                                      YamlConfiguration defaults,
                                      String path) {
        List<String> merged = new ArrayList<>(target.getStringList(path));
        List<String> original = List.copyOf(merged);
        for (String defaultTerm : defaults.getStringList(path)) {
            if (merged.size() >= 128) {
                break;
            }
            boolean exists = merged.stream().anyMatch(existing -> existing != null
                    && existing.trim().toLowerCase(Locale.ROOT)
                    .equals(defaultTerm.trim().toLowerCase(Locale.ROOT)));
            if (!exists) {
                merged.add(defaultTerm);
            }
        }
        if (merged.equals(original) && target.contains(path)) {
            return false;
        }
        target.set(path, merged);
        return true;
    }

    public PluginSettings settings() {
        return settings.get();
    }

    public ChatModerationService moderationService() {
        return moderationService;
    }

    public LanguageManager language() {
        return language;
    }

    public PluginStatistics statistics() {
        return statistics;
    }

    public AsyncSqliteStorage storage() {
        return storage;
    }

    public PlayerStateCache playerStateCache() {
        return playerStateCache;
    }

    public CensorPreferenceStore censorPreferences() {
        return censorPreferences;
    }

    public AlertPreferenceStore alertPreferences() {
        return alertPreferences;
    }

    public void reloadPluginSettings() {
        reloadConfig();
        mergeDefaultConfig();
        reloadConfig();
        language.load();
        settings.set(PluginSettings.from(getConfig(), loadRules()));
        if (censorFilter != null) {
            censorFilter.configure(settings().censorWords(), settings().censorReplacement());
        }
        if (invitationTracker != null) {
            invitationTracker.configure(
                    settings().repeatedInvitationThreshold(), settings().repeatedInvitationWindowMillis()
            );
        }
        if (storage != null) {
            storage.setRetentionDays(settings().retentionDays());
        }
        refreshOnlinePlayerPermissions();
    }

    public void refreshOnlinePlayerPermissions() {
        PluginSettings currentSettings = settings();
        for (Player player : getServer().getOnlinePlayers()) {
            playerStateCache.onJoin(player, currentSettings);
        }
    }
}
