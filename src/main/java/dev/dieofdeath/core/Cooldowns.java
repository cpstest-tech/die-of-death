package dev.dieofdeath.core;

import java.util.*;

/** Server-tick clock, so cooldowns and scheduled effects agree even when the server lags. */
public final class Cooldowns {
    private final Map<UUID, Map<String, Long>> readyAt = new HashMap<>();
    public long remaining(UUID id, String ability, long tick) {
        return Math.max(0, readyAt.getOrDefault(id, Map.of()).getOrDefault(ability, 0L) - tick);
    }
    public boolean use(UUID id, String ability, long tick, long duration) {
        if (duration < 0) throw new IllegalArgumentException("Negative cooldown");
        if (remaining(id, ability, tick) > 0) return false;
        readyAt.computeIfAbsent(id, ignored -> new HashMap<>()).put(ability, tick + duration);
        return true;
    }
    public void clear(UUID id, String ability) {
        var abilities = readyAt.get(id);
        if (abilities != null) abilities.remove(ability);
    }
    public void clear(UUID id) { readyAt.remove(id); }
    public void clear() { readyAt.clear(); }
}
