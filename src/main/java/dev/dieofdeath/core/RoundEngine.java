package dev.dieofdeath.core;

import java.util.*;

/** Pure round rules; no Bukkit dependencies or wall-clock timers. tick() advances one second. */
public final class RoundEngine {
    public enum State { WAITING, INTERMISSION, DRAFT, ACTIVE, ENDING }
    public enum Role { KILLER, CIVILIAN }
    public enum Winner { KILLERS, CIVILIANS, ABORTED }
    public record Settings(int minimum, int maximum, int intermission, int draft, int duration,
                           int ending, int killBonus, int lastMan) {
        public Settings {
            if (minimum < 2 || maximum < minimum || intermission < 1 || draft < 1 || duration < 1
                    || ending < 1 || killBonus < 0 || lastMan < 1) throw new IllegalArgumentException("Invalid round settings");
        }
    }
    public record View(State state, int remaining, int elapsed, Map<UUID, Role> roles, Set<UUID> alive,
                       boolean lastMan, String mode) {
        public long count(Role role) { return alive.stream().filter(id -> roles.get(id) == role).count(); }
    }
    public record Result(Winner winner, String reason, Set<UUID> survivors, Map<UUID, Role> roles) { }
    public sealed interface Event permits Drafted, Started, Eliminated, Finished, LastMan { }
    public record Drafted(View view) implements Event { }
    public record Started(View view) implements Event { }
    public record Eliminated(UUID id, Role role) implements Event { }
    public record Finished(Result result) implements Event { }
    public record LastMan(UUID civilian) implements Event { }

    private final Settings settings;
    private final Evilness evilness;
    private final Random random;
    private final Map<String, GameMode> modes = new LinkedHashMap<>();
    private final Set<UUID> queue = new LinkedHashSet<>();
    private final Map<UUID, Role> roles = new LinkedHashMap<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    private final List<Event> events = new ArrayList<>();
    private State state = State.WAITING;
    private GameMode mode;
    private int remaining, elapsed;
    private UUID priorityKiller;
    private boolean preparingLastMan;
    private boolean lastMan, enabled = true;

    public RoundEngine(Settings settings, Evilness evilness, Random random) {
        this.settings = settings; this.evilness = evilness; this.random = random;
        register(GameMode.classic()); mode = modes.get("classic");
    }
    public void register(GameMode mode) {
        Objects.requireNonNull(mode);
        if (!mode.id().matches("[a-z][a-z0-9_-]*") || modes.containsKey(mode.id()))
            throw new IllegalArgumentException("Invalid or duplicate mode id");
        modes.put(mode.id(), mode);
    }
    public Set<String> modeIds() { return Set.copyOf(modes.keySet()); }
    public void selectMode(String id) {
        if (state != State.WAITING && state != State.INTERMISSION) throw new IllegalStateException("Round in progress");
        if (!modes.containsKey(id)) throw new IllegalArgumentException("Unknown mode: " + id);
        mode = modes.get(id);
    }
    public void enabled(boolean value) { enabled = value; }
    public boolean join(UUID id) { return queue.add(id); }
    public Set<UUID> queued() { return Set.copyOf(queue); }
    public void leave(UUID id) {
        queue.remove(id);
        if (id.equals(priorityKiller)) priorityKiller = null;
        if (state == State.DRAFT && roles.containsKey(id)) finish(Winner.ABORTED, "A player left during the draft");
        else if (state == State.ACTIVE) eliminate(id);
        else if (state == State.INTERMISSION && queue.size() < settings.minimum()) reset();
    }
    public View view() { return new View(state, remaining, elapsed, Map.copyOf(roles), Set.copyOf(alive), lastMan, mode.id()); }
    public List<Event> drainEvents() { var copy = List.copyOf(events); events.clear(); return copy; }
    public boolean forceStart() {
        if ((state != State.WAITING && state != State.INTERMISSION) || queue.size() < settings.minimum()) return false;
        draft(); return true;
    }
    public boolean skipDraft() {
        if (state != State.DRAFT) return false;
        start(); return true;
    }
    public boolean finishEarly() {
        if (state != State.ACTIVE) return false;
        finish(Winner.CIVILIANS, "Round timer ended by an administrator"); return true;
    }
    public void prioritizeKiller(UUID id) {
        if (!queue.contains(id)) throw new IllegalArgumentException("The player must be in the queue.");
        priorityKiller = id;
    }
    public boolean preparingLastMan() { return state == State.ACTIVE && preparingLastMan; }
    public void stop() {
        enabled = false;
        if (state == State.DRAFT || state == State.ACTIVE) finish(Winner.ABORTED, "Stopped by an administrator");
        else if (state != State.ENDING) reset();
    }
    public void tick() {
        switch (state) {
            case WAITING -> {
                if (enabled && queue.size() >= settings.minimum()) { state = State.INTERMISSION; remaining = settings.intermission(); }
            }
            case INTERMISSION -> {
                if (queue.size() < settings.minimum()) reset();
                else if (--remaining <= 0) draft();
            }
            case DRAFT -> { if (--remaining <= 0) start(); }
            case ACTIVE -> {
                elapsed++;
                if (--remaining <= 0) {
                    if (preparingLastMan) {
                        preparingLastMan = false;
                        checkLastMan();
                    } else finish(Winner.CIVILIANS, "Time expired");
                }
            }
            case ENDING -> { if (--remaining <= 0) reset(); }
        }
    }
    private void draft() {
        var ordered = new ArrayList<>(queue);
        if (priorityKiller != null) {
            ordered.remove(priorityKiller);
            ordered.addFirst(priorityKiller);
        }
        var players = ordered.subList(0, Math.min(settings.maximum(), ordered.size()));
        int count = mode.killerCount(players.size());
        if (count < 1 || count >= players.size()) throw new IllegalArgumentException("Mode must leave at least one civilian");
        Set<UUID> killers;
        if (priorityKiller != null) {
            killers = new HashSet<>();
            killers.add(priorityKiller);
            priorityKiller = null;
        } else killers = new HashSet<>(evilness.choose(players, count, random));
        roles.clear(); alive.clear(); elapsed = 0; lastMan = false;
        players.forEach(id -> roles.put(id, killers.contains(id) ? Role.KILLER : Role.CIVILIAN));
        alive.addAll(players); state = State.DRAFT; remaining = settings.draft();
        events.add(new Drafted(view()));
    }
    private void start() {
        state = State.ACTIVE; remaining = Math.max(1, mode.durationSeconds(settings.duration()));
        if (mode.resetKillerEvilness()) roles.forEach((id, role) -> { if (role == Role.KILLER) evilness.set(id, 0); });
        preparingLastMan = view().count(Role.CIVILIAN) == 1;
        if (preparingLastMan) remaining = 15;
        mode.onStart(view()); events.add(new Started(view()));
    }
    public void eliminate(UUID id) {
        if (state != State.ACTIVE || !alive.remove(id)) return;
        Role role = roles.get(id);
        events.add(new Eliminated(id, role)); mode.onElimination(view(), id);
        if (view().count(Role.CIVILIAN) == 0) finish(Winner.KILLERS, "All civilians eliminated");
        else if (view().count(Role.KILLER) == 0) finish(Winner.CIVILIANS, "All killers eliminated or disconnected");
        else {
            if (role == Role.CIVILIAN && !lastMan && !preparingLastMan)
                remaining = (int) Math.min(Integer.MAX_VALUE, (long) remaining + Math.max(0, mode.killBonusSeconds(settings.killBonus())));
            checkLastMan();
        }
    }
    private void checkLastMan() {
        if (!lastMan && !preparingLastMan && view().count(Role.CIVILIAN) == 1) {
            lastMan = true; remaining = Math.max(1, mode.lastManSeconds(settings.lastMan()));
            events.add(new LastMan(alive.stream().filter(id -> roles.get(id) == Role.CIVILIAN).findFirst().orElseThrow()));
        }
    }
    private void finish(Winner winner, String reason) {
        if (state == State.ENDING) return;
        var result = new Result(winner, reason, Set.copyOf(alive), Map.copyOf(roles));
        state = State.ENDING; remaining = settings.ending();
        events.add(new Finished(result)); mode.onEnd(result);
    }
    private void reset() {
        state = State.WAITING; remaining = 0; elapsed = 0; lastMan = false; preparingLastMan = false; roles.clear(); alive.clear();
    }
}
