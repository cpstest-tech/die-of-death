package dev.dieofdeath.paper;

import java.util.*;
import org.bukkit.Location;

/** Per-round state only. It is discarded when a round ends. Durations use the game tick clock. */
final class PlayerState {
    Killer killer;
    List<Ability> loadout = List.of();
    List<List<Ability>> cards = List.of();
    int selected;
    int interruptVersion;
    double stamina = 100, maxStamina = 100, noise;
    long stunUntil, rootUntil, immuneUntil, lockUntil, blockUntil, shieldUntil, cloakUntil, stalkUntil,
            flightUntil, flightStart, detonateUntil, enragedUntil, sprintReady, tauntUntil;
    boolean loaded = true, redLight;
    long repressUntil, tetherUntil;
    UUID tetherOwner;
    Location redOrigin;
    Ability pocket;
    PlayerState(Killer killer) { this.killer = killer; }
}
