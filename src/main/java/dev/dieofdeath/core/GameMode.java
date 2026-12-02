package dev.dieofdeath.core;

/** Register implementations before selecting a mode; all callbacks run on the server thread. */
public interface GameMode {
    String id();
    default int killerCount(int players) { return 1; }
    default int durationSeconds(int configured) { return configured; }
    default int killBonusSeconds(int configured) { return configured; }
    default int lastManSeconds(int configured) { return configured; }
    default boolean resetKillerEvilness() { return true; }
    default void onStart(RoundEngine.View round) { }
    default void onElimination(RoundEngine.View round, java.util.UUID player) { }
    default void onEnd(RoundEngine.Result result) { }

    static GameMode classic() { return () -> "classic"; }
}
