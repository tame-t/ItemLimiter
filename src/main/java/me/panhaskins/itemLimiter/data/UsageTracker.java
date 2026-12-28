package me.panhaskins.itemLimiter.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import me.panhaskins.itemLimiter.ItemLimiter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Acquisition counters ("uuid:TARGET:action" -> count), persisted to a JSON file.
 * ponytail: replaces the Paper build's SQLite/MySQL storage; a flat file is enough for one server.
 */
public class UsageTracker {
    public static final UUID GLOBAL_UUID = new UUID(0L, 0L);

    private final Path file;
    private final ConcurrentHashMap<String, AtomicInteger> cache = new ConcurrentHashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ItemLimiter-Save");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean saveQueued = new AtomicBoolean();

    public UsageTracker(Path file) {
        this.file = file;
        load();
    }

    private static String cacheKey(UUID uuid, String target, String action) {
        return uuid + ":" + target.toUpperCase(Locale.ROOT) + ":" + action;
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            Map<String, Integer> data = new Gson().fromJson(Files.readString(file),
                    new TypeToken<Map<String, Integer>>() {}.getType());
            if (data != null) data.forEach((k, v) -> cache.put(k, new AtomicInteger(v)));
        } catch (Exception e) {
            ItemLimiter.LOGGER.error("Unable to load usage data from {}", file, e);
        }
    }

    public int getPlayerUsage(UUID playerId, String itemKey, String limitType) {
        AtomicInteger val = cache.get(cacheKey(playerId, itemKey, limitType));
        return val != null ? val.get() : 0;
    }

    public int getGlobalUsage(String itemKey, String limitType) {
        return getPlayerUsage(GLOBAL_UUID, itemKey, limitType);
    }

    /** Atomically increments when usage is below {@code limit}; returns false when the limit was already reached. */
    public boolean tryIncrement(UUID playerId, String itemKey, String limitType, int limit) {
        if (limit <= 0) return false;
        AtomicInteger counter = cache.computeIfAbsent(cacheKey(playerId, itemKey, limitType), k -> new AtomicInteger(0));
        int result = counter.getAndUpdate(current -> current < limit ? current + 1 : current);
        if (result >= limit) return false;
        queueSave();
        return true;
    }

    public void decrementCache(UUID playerId, String itemKey, String limitType) {
        AtomicInteger counter = cache.get(cacheKey(playerId, itemKey, limitType));
        if (counter != null) {
            counter.updateAndGet(current -> Math.max(0, current - 1));
            queueSave();
        }
    }

    private void queueSave() {
        if (saveQueued.compareAndSet(false, true)) {
            io.execute(() -> {
                saveQueued.set(false);
                write();
            });
        }
    }

    /** Flushes synchronously and stops the writer thread. */
    public void close() {
        io.shutdown();
        try {
            io.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        write();
    }

    private synchronized void write() {
        Map<String, Integer> snapshot = new HashMap<>();
        cache.forEach((k, v) -> snapshot.put(k, v.get()));
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, new Gson().toJson(snapshot));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            ItemLimiter.LOGGER.error("Unable to save usage data to {}", file, e);
        }
    }
}
