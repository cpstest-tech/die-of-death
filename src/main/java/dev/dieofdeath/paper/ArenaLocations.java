package dev.dieofdeath.paper;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Keep world names as text until use, so an unloaded world cannot break YAML loading. */
final class ArenaLocations {
    private static final Pattern LEGACY = Pattern.compile("^(\\s*)(-\\s+)?==:\\s*[\\\"']?org\\.bukkit\\.Location[\\\"']?\\s*(?:#.*)?$");

    static boolean migrate(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return false;
        String original = Files.readString(file, StandardCharsets.UTF_8);
        StringBuilder updated = new StringBuilder(); boolean arena = false, changed = false;
        for (String line : original.split("\\R", -1)) {
            if (line.matches("^arena:\\s*(?:#.*)?$")) arena = true;
            else if (!line.isBlank() && !Character.isWhitespace(line.charAt(0)) && !line.startsWith("#")) arena = false;
            var match = LEGACY.matcher(line);
            if (arena && match.matches()) {
                changed = true;
                // A list item keeps its dash; the mapping continues on the following lines.
                if (match.group(2) != null) updated.append(match.group(1)).append('-').append('\n');
            } else updated.append(line).append('\n');
        }
        if (!changed) return false;
        Path backup = file.resolveSibling(file.getFileName() + ".locations-v1.bak");
        if (!Files.exists(backup)) Files.copy(file, backup);
        Path temporary = Files.createTempFile(file.getParent(), "arena-locations-", ".tmp");
        try {
            Files.writeString(temporary, updated.toString(), StandardCharsets.UTF_8);
            try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
        return true;
    }
    private static Map<?, ?> fields(Object raw) {
        if (raw instanceof ConfigurationSection section) return section.getValues(false);
        if (raw instanceof Map<?, ?> map) return map;
        if (raw instanceof Location location) return write(location);
        return Map.of();
    }
    static String worldName(Object raw) {
        Object value = fields(raw).get("world"); return value instanceof String name ? name : "";
    }
    static Location read(Object raw) {
        if (raw instanceof Location location) return location.getWorld() == null ? null : location.clone();
        Map<?, ?> map = fields(raw); World world = Bukkit.getWorld(worldName(raw));
        if (world == null) return null;
        try {
            double x = coordinate(map, "x"), y = coordinate(map, "y"), z = coordinate(map, "z");
            float yaw = (float) optional(map, "yaw"), pitch = (float) optional(map, "pitch");
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return null;
            return new Location(world, x, y, z, yaw, pitch);
        } catch (IllegalArgumentException ex) { return null; }
    }
    private static double coordinate(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Missing coordinate: " + key);
        return number.doubleValue();
    }
    private static double optional(Map<?, ?> map, String key) { return map.containsKey(key) ? coordinate(map, key) : 0; }
    static Map<String, Object> write(Location location) {
        var result = new LinkedHashMap<String, Object>();
        result.put("world", location.getWorld() == null ? "" : location.getWorld().getName());
        result.put("x", location.getX()); result.put("y", location.getY()); result.put("z", location.getZ());
        result.put("yaw", location.getYaw()); result.put("pitch", location.getPitch()); return result;
    }
    static Set<String> missingWorlds(FileConfiguration config) {
        Set<String> result = new LinkedHashSet<>();
        List<Object> locations = new ArrayList<>(); locations.add(config.get("arena.lobby")); locations.add(config.get("arena.killer"));
        locations.addAll(config.getList("arena.civilians", List.of()));
        for (Object raw : locations) {
            String name = worldName(raw);
            if (!name.isBlank() && Bukkit.getWorld(name) == null) result.add(name);
        }
        return result;
    }
    static void changeWorld(FileConfiguration config, String name) {
        if (Bukkit.getWorld(name) == null) throw new IllegalArgumentException("Mondo non caricato: " + name);
        for (String key : List.of("arena.lobby", "arena.killer")) {
            var map = new LinkedHashMap<String, Object>(); fields(config.get(key)).forEach((k, v) -> map.put(k.toString(), v));
            if (!map.isEmpty()) { map.remove("=="); map.put("world", name); config.set(key, map); }
        }
        List<Map<String, Object>> civilians = new ArrayList<>();
        for (Object raw : config.getList("arena.civilians", List.of())) {
            var map = new LinkedHashMap<String, Object>(); fields(raw).forEach((k, v) -> map.put(k.toString(), v));
            if (!map.isEmpty()) { map.remove("=="); map.put("world", name); civilians.add(map); }
        }
        config.set("arena.civilians", civilians);
    }
}
