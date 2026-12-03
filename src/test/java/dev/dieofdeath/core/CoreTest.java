package dev.dieofdeath.core;

import java.util.*;
import static dev.dieofdeath.core.RoundEngine.*;

/** Dependency-free rule tests; run with scripts/test-core.sh or Gradle coreTest. */
public final class CoreTest {
    private static int assertions;
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3), D = new UUID(0, 4);
    private static Settings settings() { return new Settings(2, 9, 2, 2, 180, 2, 20, 60); }
    private static RoundEngine engine(Evilness evilness) { return new RoundEngine(settings(), evilness, new Random(7)); }
    private static void check(boolean condition, String reason) {
        assertions++; if (!condition) throw new AssertionError(reason);
    }
    private static void expect(Class<? extends Exception> type, Runnable operation) {
        try { operation.run(); } catch (Exception e) { check(type.isInstance(e), "Unexpected exception: " + e); return; }
        throw new AssertionError("Expected " + type.getSimpleName());
    }
    private static void tick(RoundEngine e, int count) { for (int i = 0; i < count; i++) e.tick(); }
    private static void activate(RoundEngine e, UUID... ids) {
        for (UUID id : ids) e.join(id);
        check(e.forceStart(), "Force start with enough players"); tick(e, 2);
        check(e.view().state() == State.ACTIVE, "Draft advances to active");
    }
    public static void main(String[] args) {
        evilness(); transitions(); timeout(); selection(); disconnects(); lastMan(); adminRound(); limits(); modes(); cooldowns(); snapshots();
        System.out.println("Core tests passed: " + assertions + " assertions");
    }
    private static void evilness() {
        Evilness e = new Evilness();
        check(e.get(A) == 0, "Default evilness"); e.add(A, .25); e.add(A, .5);
        check(e.get(A) == .75, "Fractional evilness");
        expect(IllegalArgumentException.class, () -> e.set(A, Double.NaN));
        expect(IllegalArgumentException.class, () -> e.set(A, Double.POSITIVE_INFINITY));
        expect(IllegalArgumentException.class, () -> e.set(A, -1));
        expect(UnsupportedOperationException.class, () -> e.snapshot().put(B, 1.0));
        e.set(B, 9); e.set(C, 4);
        check(e.choose(List.of(A, B, C), 1, new Random()).equals(List.of(B)), "Highest evilness wins");
        check(e.choose(List.of(A, B, C), 2, new Random()).equals(List.of(B, C)), "Multiple killers use ordered evilness");
        expect(IllegalArgumentException.class, () -> e.choose(List.of(A, B), 2, new Random()));
        Set<UUID> winners = new HashSet<>();
        for (int i = 0; i < 100; i++) winners.add(new Evilness().choose(List.of(A, B, C), 1, new Random(i)).getFirst());
        check(winners.size() == 3, "Ties are randomized rather than insertion biased");
    }
    private static void transitions() {
        var e = engine(new Evilness());
        tick(e, 20); check(e.view().state() == State.WAITING, "No empty rounds");
        e.join(A); check(!e.forceStart(), "Minimum players enforced");
        e.join(B); e.tick(); check(e.view().state() == State.INTERMISSION && e.view().remaining() == 2, "Intermission starts");
        e.leave(B); check(e.view().state() == State.WAITING, "Intermission cancelled when population falls");
        e.join(B); tick(e, 3); check(e.view().state() == State.DRAFT, "Countdown enters draft");
        tick(e, 2); check(e.view().state() == State.ACTIVE, "Draft enters active");
        e.stop(); check(e.view().state() == State.ENDING, "Stop finishes round");
        tick(e, 2); check(e.view().state() == State.WAITING, "Ending returns to waiting");
        tick(e, 10); check(e.view().state() == State.WAITING, "Stop disables automatic rounds");
        check(e.queued().size() == 2, "Queued players persist across rounds");
    }
    private static void timeout() {
        var e = engine(new Evilness()); activate(e, A, B, C);
        check(e.view().remaining() == 180, "Configured duration"); tick(e, 180);
        var results = e.drainEvents().stream().filter(Finished.class::isInstance).map(Finished.class::cast).toList();
        check(results.size() == 1 && results.getFirst().result().winner() == Winner.CIVILIANS, "Timeout gives civilians exactly one win");
        e.eliminate(A); e.eliminate(B); e.stop();
        check(e.drainEvents().isEmpty(), "No duplicate finish after time expired");
    }
    private static void selection() {
        var evilness = new Evilness(); evilness.set(A, 10); evilness.set(B, 6);
        var e = engine(evilness); e.join(A); e.join(B); e.join(C); e.forceStart();
        check(e.view().roles().get(A) == Role.KILLER, "Highest evilness selected");
        check(evilness.get(A) == 10, "Do not consume evilness during draft");
        tick(e, 2); check(evilness.get(A) == 0 && evilness.get(B) == 6, "Reset only chosen killer on active start");
    }
    private static void disconnects() {
        var evilness = new Evilness(); evilness.set(A, 10);
        var draft = engine(evilness); draft.join(A); draft.join(B); draft.forceStart(); draft.leave(B);
        check(draft.view().state() == State.ENDING && evilness.get(A) == 10, "Draft disconnect aborts without consuming evilness");
        check(draft.drainEvents().stream().anyMatch(x -> x instanceof Finished f && f.result().winner() == Winner.ABORTED), "Draft abort event");
        var e = engine(evilness); activate(e, A, B, C); e.drainEvents(); e.leave(A);
        check(e.view().state() == State.ENDING, "Killer disconnect ends round");
        check(e.drainEvents().stream().anyMatch(x -> x instanceof Finished f && f.result().winner() == Winner.CIVILIANS), "Civilians win on killer disconnect");
        var f = engine(new Evilness()); activate(f, A, B); UUID civilian = f.view().roles().entrySet().stream().filter(x -> x.getValue() == Role.CIVILIAN).findFirst().orElseThrow().getKey();
        f.drainEvents(); f.leave(civilian);
        check(f.drainEvents().stream().anyMatch(x -> x instanceof Finished result && result.result().winner() == Winner.KILLERS), "Last civilian disconnect gives killer victory");
        check(!f.queued().contains(civilian), "Disconnected players leave queue");
    }
    private static void lastMan() {
        var evilness = new Evilness(); evilness.set(A, 10);
        var e = engine(evilness); activate(e, A, B, C, D); e.drainEvents();
        tick(e, 10); e.eliminate(B); check(e.view().remaining() == 190, "Kill extends clock before LMS");
        e.eliminate(C); check(e.view().lastMan() && e.view().remaining() == 60, "LMS resets clock once");
        tick(e, 5); e.eliminate(C); check(e.view().remaining() == 55, "Repeated elimination cannot reset clock");
        check(e.drainEvents().stream().filter(LastMan.class::isInstance).count() == 1, "Exactly one LMS event");
        e.eliminate(D); check(e.view().state() == State.ENDING, "Final kill ends round");
    }
    private static void adminRound() {
        var evilness = new Evilness();
        evilness.set(A, 99);
        var e = new RoundEngine(new Settings(2, 2, 30, 15, 180, 2, 20, 60), evilness, new Random(7));
        e.join(A); e.join(B); e.join(C);
        e.prioritizeKiller(C);
        e.tick();
        check(e.view().remaining() == 30, "Intermission has its own thirty-second timer");
        check(e.forceStart(), "Admin can skip intermission");
        check(e.view().roles().equals(Map.of(A, Role.CIVILIAN, C, Role.KILLER)), "Forced killer bypasses evilness and queue cap");
        check(e.skipDraft(), "Admin can skip the rest of the draft");
        check(e.preparingLastMan() && !e.view().lastMan() && e.view().remaining() == 15, "Round is active before the duel");
        tick(e, 14);
        check(!e.view().lastMan() && e.view().remaining() == 1, "Entire preparation period is available");
        e.tick();
        check(!e.preparingLastMan() && e.view().lastMan() && e.view().remaining() == 60, "Duel starts with its full clock");
        check(e.drainEvents().stream().filter(LastMan.class::isInstance).count() == 1, "Preparation emits a single LMS event");
        check(e.finishEarly() && !e.finishEarly(), "Admin finishes an active round once");
        tick(e, 2);
        check(e.forceStart() && e.view().roles().get(A) == Role.KILLER, "Priority is consumed after one selection");
    }
    private static void limits() {
        var e = new RoundEngine(new Settings(2, 3, 1, 1, 10, 1, 0, 5), new Evilness(), new Random());
        e.join(A); e.join(B); e.join(C); e.join(D); e.forceStart();
        check(e.view().roles().size() == 3 && !e.view().roles().containsKey(D), "Maximum limits current round; extras wait");
        check(e.queued().contains(D), "Extra player stays in queue");
        e.leave(D); check(e.view().state() == State.DRAFT, "Waiting player leaving does not abort draft");
        expect(IllegalArgumentException.class, () -> new Settings(1, 9, 2, 2, 10, 1, 0, 5));
        expect(IllegalArgumentException.class, () -> new Settings(2, 9, 0, 2, 10, 1, 0, 5));
    }
    private static void modes() {
        var evilness = new Evilness(); evilness.set(A, 10); evilness.set(B, 9);
        var e = engine(evilness); int[] callbacks = {0, 0, 0};
        GameMode special = new GameMode() {
            public String id() { return "double_trouble"; }
            public int killerCount(int players) { return 2; }
            public int durationSeconds(int configured) { return 90; }
            public boolean resetKillerEvilness() { return false; }
            public void onStart(View view) { callbacks[0]++; }
            public void onElimination(View view, UUID player) { callbacks[1]++; }
            public void onEnd(Result result) { callbacks[2]++; }
        };
        e.register(special); e.selectMode("double_trouble"); activate(e, A, B, C, D);
        check(e.view().count(Role.KILLER) == 2 && e.view().remaining() == 90, "Mode changes killer count and clock");
        check(evilness.get(A) == 10 && evilness.get(B) == 9, "Mode may preserve killer evilness");
        expect(IllegalStateException.class, () -> e.selectMode("classic"));
        e.eliminate(A); check(e.view().state() == State.ACTIVE, "One of multiple killers can disconnect without ending round");
        e.eliminate(B); check(e.view().state() == State.ENDING, "All killers eliminated ends round");
        check(Arrays.equals(callbacks, new int[]{1, 2, 1}), "Mode hooks run once per event");
        expect(IllegalArgumentException.class, () -> e.register(special));
        expect(IllegalArgumentException.class, () -> e.register(() -> "Not valid"));
    }
    private static void cooldowns() {
        var c = new Cooldowns();
        check(c.use(A, "punch", 100, 40), "First cast succeeds");
        check(!c.use(A, "punch", 100, 40), "Double click cannot bypass cooldown");
        check(c.use(A, "dash", 100, 20) && c.use(B, "punch", 100, 40), "Abilities and players have independent cooldowns");
        check(c.remaining(A, "punch", 139) == 1, "Cooldown boundary");
        check(c.use(A, "punch", 140, 40), "Cast succeeds exactly at boundary");
        c.clear(A); check(c.remaining(A, "punch", 140) == 0 && c.remaining(B, "punch", 100) == 40, "Per-player cleanup");
        c.clear(); check(c.remaining(B, "punch", 100) == 0, "Round cleanup");
    }
    private static void snapshots() {
        var e = engine(new Evilness()); activate(e, A, B, C); View before = e.view();
        expect(UnsupportedOperationException.class, () -> before.alive().clear());
        expect(UnsupportedOperationException.class, () -> before.roles().clear());
        UUID civilian = before.roles().entrySet().stream().filter(x -> x.getValue() == Role.CIVILIAN).findFirst().orElseThrow().getKey();
        e.eliminate(civilian); check(before.alive().contains(civilian), "Mode view cannot mutate across callbacks");
        check(!e.view().alive().contains(civilian), "New view reflects elimination");
    }
}
