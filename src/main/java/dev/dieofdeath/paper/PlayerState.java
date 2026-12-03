package dev.dieofdeath.paper;

import java.util.*;

/** Per-round state only. It is discarded when a round ends. Durations use the game tick clock. */
final class PlayerState {
    Killer killer;
    List<Ability> loadout = List.of();
    List<List<Ability>> cards = List.of();
    final List<Ability> granted = new ArrayList<>();
    int selected;
    int interruptVersion;
    double stamina = 100, maxStamina = 100, noise;
    long stunUntil, rootUntil, immuneUntil, lockUntil, blockUntil, shieldUntil, cloakUntil, stalkUntil,
            flightUntil, flightStart, detonateUntil, enragedUntil, sprintReady, tauntUntil;
    boolean loaded = true;
    long tetherUntil, noisyUntil;
    UUID tetherOwner, markOwner, riftTarget, lastNoiseSource;
    Ability pocket;
    Ability primary(long tick) {
        return killer == Killer.HARKEN && enragedUntil > tick ? Ability.SWING : killer.primary();
    }
    Ability special(long tick) {
        Ability calm = killer.specials.get(selected);
        if (killer != Killer.HARKEN || enragedUntil <= tick) return calm;
        return switch (calm) {
            case REPRESS -> Ability.PUMMEL;
            case AGITATION -> Ability.LIGHT_PIERCER;
            default -> calm;
        };
    }
    PlayerState(Killer killer) { this.killer = killer; }
}
