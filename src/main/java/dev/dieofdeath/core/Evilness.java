package dev.dieofdeath.core;

import java.util.*;

/** Values are UUID based and may contain fractions. Only the server thread mutates this ledger. */
public final class Evilness {
    private final Map<UUID, Double> values = new HashMap<>();
    public double get(UUID id) { return values.getOrDefault(id, 0.0); }
    public void set(UUID id, double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid evilness");
        values.put(id, value);
    }
    public void add(UUID id, double amount) { set(id, get(id) + amount); }
    public Map<UUID, Double> snapshot() { return Map.copyOf(values); }
    public List<UUID> choose(Collection<UUID> candidates, int count, Random random) {
        if (count < 1 || count >= candidates.size()) throw new IllegalArgumentException("Need civilians and killers");
        var sorted = new ArrayList<>(new LinkedHashSet<>(candidates));
        Collections.shuffle(sorted, random); // Stable sort preserves randomized order among ties.
        sorted.sort(Comparator.comparingDouble(this::get).reversed());
        return List.copyOf(sorted.subList(0, count));
    }
}
