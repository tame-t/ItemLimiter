package me.panhaskins.itemLimiter.util;

import me.panhaskins.itemLimiter.ItemLimiter;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Minimal read-only stand-in for Bukkit's ConfigurationSection, backed by SnakeYAML. */
public final class Yaml {
    private final Map<String, Object> map;
    private final String path;

    private Yaml(Map<String, Object> map, String path) {
        this.map = map;
        this.path = path;
    }

    /** Copies {@code /name} from the mod jar to {@code dir/name} if missing, then loads it. */
    public static Yaml load(Path dir, String name) {
        Path file = dir.resolve(name);
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(dir);
                try (InputStream in = Yaml.class.getResourceAsStream("/" + name)) {
                    if (in != null) Files.copy(in, file);
                }
            }
            if (!Files.exists(file)) return new Yaml(new LinkedHashMap<>(), "");
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                Object root = new org.yaml.snakeyaml.Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
                return new Yaml(normalize(root), "");
            }
        } catch (Exception e) {
            ItemLimiter.LOGGER.error("Failed to load {}", file, e);
            return new Yaml(new LinkedHashMap<>(), "");
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> normalize(Object node) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (node instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                Object v = e.getValue();
                out.put(String.valueOf(e.getKey()), v instanceof Map ? normalize(v) : v);
            }
        }
        return out;
    }

    public String getCurrentPath() { return path; }

    public Object get(String key) {
        Object current = map;
        for (String part : key.split("\\.")) {
            if (!(current instanceof Map<?, ?> m)) return null;
            current = m.get(part);
        }
        return current;
    }

    public boolean contains(String key) { return get(key) != null; }

    public boolean isSet(String key) { return contains(key); }

    public Set<String> getKeys() { return new LinkedHashSet<>(map.keySet()); }

    @SuppressWarnings("unchecked")
    public Yaml getSection(String key) {
        return get(key) instanceof Map<?, ?> m
                ? new Yaml((Map<String, Object>) m, path.isEmpty() ? key : path + "." + key)
                : null;
    }

    public String getString(String key) { return getString(key, null); }

    public String getString(String key, String def) {
        Object v = get(key);
        return v == null || v instanceof Map || v instanceof List ? def : String.valueOf(v);
    }

    public int getInt(String key, int def) {
        return get(key) instanceof Number n ? n.intValue() : def;
    }

    public boolean getBoolean(String key, boolean def) {
        return get(key) instanceof Boolean b ? b : def;
    }

    public List<String> getStringList(String key) {
        List<String> out = new ArrayList<>();
        if (get(key) instanceof List<?> list) {
            for (Object o : list) {
                if (o != null && !(o instanceof Map) && !(o instanceof List)) out.add(String.valueOf(o));
            }
        }
        return out;
    }
}
