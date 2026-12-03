package dev.dieofdeath.paper;

import dev.dieofdeath.core.Evilness;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Write to a sibling file, then replace, so an interrupted save does not truncate the ledger. */
final class FilesStore {
    private final File file;
    private final Map<UUID, Killer> killers = new HashMap<>();
    record Score(String name, int wins) { }
    private final Map<UUID, Score> civilianWins = new HashMap<>();
    private final Map<UUID, Score> killerWins = new HashMap<>();
    void win(UUID id, String name, boolean killer) {
        var scores = killer ? killerWins : civilianWins;
        scores.compute(id, (ignored, score) -> new Score(name, score == null ? 1 : score.wins() + 1));
    }
    List<Score> ranking(boolean killer) {
        return (killer ? killerWins : civilianWins).values().stream()
                .sorted(Comparator.comparingInt(Score::wins).reversed().thenComparing(Score::name)).limit(5).toList();
    }
    FilesStore(File folder) { file = new File(folder, "players.yml"); }
    void load(Evilness ledger) {
        var yaml = YamlConfiguration.loadConfiguration(file);
        var section = yaml.getConfigurationSection("players");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                String name = section.getString(key + ".name", id.toString().substring(0, 8));
                int civilian = section.getInt(key + ".civilian-wins");
                int killer = section.getInt(key + ".killer-wins");
                if (civilian > 0) civilianWins.put(id, new Score(name, civilian));
                if (killer > 0) killerWins.put(id, new Score(name, killer));
                ledger.set(id, yaml.getDouble("players." + key + ".evilness", 0));
                killers.put(id, Killer.valueOf(yaml.getString("players." + key + ".killer", "PURSUER")));
            } catch (IllegalArgumentException ignored) { /* Skip malformed entries without losing the remaining players. */ }
        }
    }
    Killer killer(UUID id) { return killers.getOrDefault(id, Killer.PURSUER); }
    void killer(UUID id, Killer killer) { killers.put(id, killer); }
    void save(Evilness ledger) throws IOException {
        var yaml = new YamlConfiguration();
        Set<UUID> all = new HashSet<>(ledger.snapshot().keySet()); all.addAll(killers.keySet());
        all.addAll(civilianWins.keySet()); all.addAll(killerWins.keySet());
        for (UUID id : all) {
            yaml.set("players." + id + ".evilness", ledger.get(id));
            yaml.set("players." + id + ".killer", killer(id).name());
            Score civilian = civilianWins.get(id), killer = killerWins.get(id);
            if (civilian != null) {
                yaml.set("players." + id + ".name", civilian.name());
                yaml.set("players." + id + ".civilian-wins", civilian.wins());
            }
            if (killer != null) {
                yaml.set("players." + id + ".name", killer.name());
                yaml.set("players." + id + ".killer-wins", killer.wins());
            }
        }
        atomicSave(yaml, file);
    }
    static void atomicSave(YamlConfiguration yaml, File file) throws IOException {
        Files.createDirectories(file.toPath().getParent());
        Path temp = Files.createTempFile(file.toPath().getParent(), file.getName(), ".tmp");
        try {
            yaml.save(temp.toFile());
            try { Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
