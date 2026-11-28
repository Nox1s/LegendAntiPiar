package ru.legendmine.antipiar.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Единственный владелец SQLite Connection — выделенный writer thread.
 * Методы submit* выполняют только non-blocking offer() в ограниченные очереди.
 */
public final class AsyncSqliteStorage implements AutoCloseable {

    private static final int BATCH_SIZE = 100;
    private static final int INCIDENT_QUEUE_CAPACITY = 2_048;
    private static final int HISTORY_QUEUE_CAPACITY = 8_192;
    private static final long IDLE_PARK_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final long RETRY_PARK_NANOS = TimeUnit.SECONDS.toNanos(2);

    private final Logger logger;
    private final Path databasePath;
    private final BoundedMpscQueue<StorageRecord> incidents = new BoundedMpscQueue<>(INCIDENT_QUEUE_CAPACITY);
    private final BoundedMpscQueue<StorageRecord> history = new BoundedMpscQueue<>(HISTORY_QUEUE_CAPACITY);
    private final LongAdder droppedIncidents = new LongAdder();
    private final LongAdder droppedHistory = new LongAdder();
    private final LongAdder failedWrites = new LongAdder();
    private final AtomicInteger submissionsInFlight = new AtomicInteger();

    private volatile boolean running;
    private volatile boolean waitingForWork;
    private volatile int retentionDays;
    private final AtomicBoolean cleanupRequested = new AtomicBoolean(true);
    private Thread worker;

    public AsyncSqliteStorage(Logger logger, Path databasePath, int retentionDays) {
        this.logger = logger;
        this.databasePath = databasePath;
        setRetentionDays(retentionDays);
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = Math.max(1, Math.min(3_650, retentionDays));
        cleanupRequested.set(true);
        wakeWorker();
    }

    public synchronized void start() {
        if (worker != null) {
            return;
        }
        running = true;
        worker = new Thread(this::runWriter, "LegendAntiPiar-SQLite");
        // I/O-зависание хранилища не должно удерживать процесс сервера при остановке.
        worker.setDaemon(true);
        worker.start();
    }

    public void submitIncident(UUID playerId, String playerName, String reason, String sample) {
        if (!beginSubmission()) {
            droppedIncidents.increment();
            return;
        }
        try {
            StorageRecord record = new IncidentRecord(
                    playerId.toString(), safeName(playerName), reason, sample, System.currentTimeMillis()
            );
            if (!incidents.offer(record)) {
                droppedIncidents.increment();
            }
        } finally {
            endSubmission();
        }
    }

    public void submitHistory(UUID playerId, String playerName, String message) {
        if (!beginSubmission()) {
            droppedHistory.increment();
            return;
        }
        try {
            StorageRecord record = new HistoryRecord(
                    playerId.toString(), safeName(playerName), limit(message, 2_048), System.currentTimeMillis()
            );
            if (!history.offer(record)) {
                droppedHistory.increment();
            }
        } finally {
            endSubmission();
        }
    }

    public int incidentQueueSize() {
        return incidents.size();
    }

    public int historyQueueSize() {
        return history.size();
    }

    public long droppedRecords() {
        return droppedIncidents.sum() + droppedHistory.sum() + failedWrites.sum();
    }

    @Override
    public synchronized void close() {
        running = false;
        wakeWorker();
        Thread currentWorker = worker;
        if (currentWorker != null) {
            currentWorker.interrupt();
        }
    }

    private void runWriter() {
        Connection connection = null;
        boolean connectionWarningLogged = false;
        long lastCleanupAt = 0L;

        try {
            while (running || hasPendingRecords() || submissionsInFlight.get() > 0) {
                if (connection == null) {
                    try {
                        connection = openConnection();
                        cleanupOldRecords(connection);
                        cleanupRequested.set(false);
                        lastCleanupAt = System.currentTimeMillis();
                        if (connectionWarningLogged) {
                            logger.info("Соединение с SQLite восстановлено.");
                        }
                        connectionWarningLogged = false;
                    } catch (SQLException | IOException exception) {
                        if (!running && submissionsInFlight.get() == 0) {
                            discardPendingRecords();
                            break;
                        }
                        if (!connectionWarningLogged) {
                            logger.log(Level.WARNING,
                                    "SQLite пока недоступна. Записи остаются в ограниченных очередях; чат продолжает работать.",
                                    exception);
                            connectionWarningLogged = true;
                        }
                        LockSupport.parkNanos(RETRY_PARK_NANOS);
                        continue;
                    }
                }

                if (cleanupRequested.get()
                        || System.currentTimeMillis() - lastCleanupAt >= TimeUnit.DAYS.toMillis(1)) {
                    try {
                        cleanupRequested.set(false);
                        cleanupOldRecords(connection);
                        lastCleanupAt = System.currentTimeMillis();
                    } catch (SQLException exception) {
                        cleanupRequested.set(true);
                        logger.log(Level.WARNING, "Не удалось выполнить очистку старых записей SQLite.", exception);
                        closeQuietly(connection);
                        connection = null;
                        connectionWarningLogged = true;
                        continue;
                    }
                }

                StorageRecord first = pollNextRecord();
                if (first == null) {
                    if (!running && !hasPendingRecords() && submissionsInFlight.get() == 0) {
                        break;
                    }
                    parkWhenIdle();
                    continue;
                }

                List<StorageRecord> batch = collectBatch(first);
                try {
                    writeBatch(connection, batch);
                } catch (SQLException exception) {
                    failedWrites.add(batch.size());
                    logger.log(Level.WARNING,
                            "Не удалось записать пакет в SQLite. Потеряно записей: " + batch.size(), exception);
                    closeQuietly(connection);
                    connection = null;
                    connectionWarningLogged = true;
                }
            }
        } catch (RuntimeException exception) {
            running = false;
            logger.log(Level.SEVERE, "SQLite writer остановился из-за внутренней ошибки.", exception);
        } finally {
            // Не очищаем очередь, пока producer завершает уже начатую неблокирующую отправку.
            while (submissionsInFlight.get() > 0) {
                LockSupport.parkNanos(TimeUnit.MICROSECONDS.toNanos(100));
            }
            closeQuietly(connection);
            deregisterJdbcDriver();
            if (hasPendingRecords()) {
                discardPendingRecords();
            }
        }
    }

    private void deregisterJdbcDriver() {
        ClassLoader pluginClassLoader = getClass().getClassLoader();
        var drivers = DriverManager.getDrivers();
        while (drivers.hasMoreElements()) {
            var driver = drivers.nextElement();
            if (driver.getClass().getClassLoader() == pluginClassLoader) {
                try {
                    DriverManager.deregisterDriver(driver);
                } catch (SQLException exception) {
                    logger.log(Level.FINE, "Не удалось освободить SQLite JDBC driver.", exception);
                }
            }
        }
    }

    private Connection openConnection() throws SQLException, IOException {
        try {
            // JDBC-драйвер находится в classloader плагина и загружается сервером через plugin.yml -> libraries.
            Class.forName("org.sqlite.JDBC", true, getClass().getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new SQLException("SQLite JDBC driver не был загружен серверным library loader.", exception);
        }

        Path parent = databasePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databasePath.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA busy_timeout=1000");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS incidents (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        player_uuid TEXT NOT NULL,
                        player_name TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        message_sample TEXT,
                        created_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS chat_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        player_uuid TEXT NOT NULL,
                        player_name TEXT NOT NULL,
                        message TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_incidents_created_at ON incidents(created_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_incidents_player_uuid ON incidents(player_uuid)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_history_created_at ON chat_history(created_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_history_player_uuid ON chat_history(player_uuid)");
        } catch (SQLException exception) {
            closeQuietly(connection);
            throw exception;
        }
        try {
            connection.setAutoCommit(false);
            return connection;
        } catch (SQLException exception) {
            closeQuietly(connection);
            throw exception;
        }
    }

    private void cleanupOldRecords(Connection connection) throws SQLException {
        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays);
        try (PreparedStatement incidentsStatement = connection.prepareStatement(
                     "DELETE FROM incidents WHERE created_at < ?");
             PreparedStatement historyStatement = connection.prepareStatement(
                     "DELETE FROM chat_history WHERE created_at < ?")) {
            incidentsStatement.setLong(1, cutoff);
            historyStatement.setLong(1, cutoff);
            incidentsStatement.executeUpdate();
            historyStatement.executeUpdate();
            connection.commit();
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }
            throw exception;
        }
    }

    private void writeBatch(Connection connection, List<StorageRecord> records) throws SQLException {
        try (PreparedStatement incidentStatement = connection.prepareStatement(
                     "INSERT INTO incidents(player_uuid, player_name, reason, message_sample, created_at) VALUES (?, ?, ?, ?, ?)" );
             PreparedStatement historyStatement = connection.prepareStatement(
                     "INSERT INTO chat_history(player_uuid, player_name, message, created_at) VALUES (?, ?, ?, ?)")) {

            for (StorageRecord record : records) {
                if (record instanceof IncidentRecord incident) {
                    incidentStatement.setString(1, incident.playerUuid());
                    incidentStatement.setString(2, incident.playerName());
                    incidentStatement.setString(3, incident.reason());
                    incidentStatement.setString(4, incident.messageSample());
                    incidentStatement.setLong(5, incident.createdAt());
                    incidentStatement.addBatch();
                } else if (record instanceof HistoryRecord message) {
                    historyStatement.setString(1, message.playerUuid());
                    historyStatement.setString(2, message.playerName());
                    historyStatement.setString(3, message.message());
                    historyStatement.setLong(4, message.createdAt());
                    historyStatement.addBatch();
                }
            }

            incidentStatement.executeBatch();
            historyStatement.executeBatch();
            connection.commit();
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }
            throw exception;
        }
    }

    private List<StorageRecord> collectBatch(StorageRecord first) {
        List<StorageRecord> records = new ArrayList<>(BATCH_SIZE);
        records.add(first);

        while (records.size() < BATCH_SIZE) {
            StorageRecord next = incidents.poll();
            if (next == null) {
                next = history.poll();
            }
            if (next == null) {
                break;
            }
            records.add(next);
        }
        return records;
    }

    private StorageRecord pollNextRecord() {
        StorageRecord incident = incidents.poll();
        return incident != null ? incident : history.poll();
    }

    private boolean hasPendingRecords() {
        return !incidents.isEmpty() || !history.isEmpty();
    }

    private void discardPendingRecords() {
        int discardedIncidents = incidents.clear();
        int discardedHistory = history.clear();
        droppedIncidents.add(discardedIncidents);
        droppedHistory.add(discardedHistory);
        if (discardedIncidents + discardedHistory > 0) {
            logger.warning("При остановке SQLite не удалось сохранить "
                    + (discardedIncidents + discardedHistory) + " фоновых записей.");
        }
    }

    private boolean beginSubmission() {
        if (!running) {
            return false;
        }
        submissionsInFlight.incrementAndGet();
        if (!running) {
            submissionsInFlight.decrementAndGet();
            wakeWorker();
            return false;
        }
        return true;
    }

    private void endSubmission() {
        submissionsInFlight.decrementAndGet();
        wakeWorker();
    }

    private void parkWhenIdle() {
        waitingForWork = true;
        try {
            // Повторная проверка закрывает гонку producer между poll() и park().
            if (running && !hasPendingRecords() && submissionsInFlight.get() == 0
                    && !cleanupRequested.get()) {
                LockSupport.parkNanos(IDLE_PARK_NANOS);
            }
        } finally {
            waitingForWork = false;
        }
    }

    private void wakeWorker() {
        Thread currentWorker = worker;
        if (currentWorker != null && waitingForWork) {
            LockSupport.unpark(currentWorker);
        }
    }

    private static String safeName(String name) {
        return name == null || name.isBlank() ? "unknown" : limit(name, 16);
    }

    private static String limit(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException ignored) {
            // Закрытие ресурса при завершении writer thread — best effort.
        }
    }

    private sealed interface StorageRecord permits IncidentRecord, HistoryRecord {
    }

    private record IncidentRecord(
            String playerUuid,
            String playerName,
            String reason,
            String messageSample,
            long createdAt
    ) implements StorageRecord {
    }

    private record HistoryRecord(
            String playerUuid,
            String playerName,
            String message,
            long createdAt
    ) implements StorageRecord {
    }
}
