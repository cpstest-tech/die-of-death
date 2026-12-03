package dev.dieofdeath.paper;

import dev.dieofdeath.core.RoundEngine.Role;
import dev.dieofdeath.core.RoundEngine.State;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Team;

import java.util.*;

final class LastStand {
    enum Variant {
        DEFAULT("Last Man Standing", "last_man"), SHOWTIME("Showtime", "showtime"),
        VIGILANTE("Vigilante Shootdown", "vigilante-shootdown"), CARELESS("Careless", "careless");
        final String title, id;
        Variant(String title, String id) { this.title = title; this.id = id; }
    }

    private record Outline(Player player, Team previous, boolean wasGlowing) { }
    private final Game game;
    private final Map<UUID, Outline> outlines = new HashMap<>();
    private Team team;
    private long started;
    Variant variant = Variant.DEFAULT;

    LastStand(Game game) { this.game = game; }

    void start(UUID civilian) {
        started = game.tick;
        var state = game.players.get(civilian);
        var killers = game.alive(Role.KILLER);
        if (state == null || killers.size() != 1) return;
        if (state.loadout.contains(Ability.BANANA) && killers.stream().anyMatch(p -> game.data(p).killer == Killer.ARTFUL))
            variant = Variant.SHOWTIME;
        else if (state.loadout.contains(Ability.REVOLVER) && killers.stream().anyMatch(p -> game.data(p).killer == Killer.KILLDROID))
            variant = Variant.VIGILANTE;
        else if (state.loadout.contains(Ability.CARETAKER)) variant = Variant.CARELESS;
    }

    void tick() {
        if (!game.engine.view().lastMan() || game.engine.view().state() != State.ACTIVE) return;
        long age = game.tick - started;
        Set<UUID> visible = new HashSet<>();
        if (age % 300 < 200) mark(game.alive(Role.CIVILIAN), visible);
        if (age < 200) mark(game.alive(Role.KILLER), visible);
        for (UUID id : List.copyOf(outlines.keySet())) if (!visible.contains(id)) remove(id);
    }

    private void mark(List<Player> players, Set<UUID> visible) {
        for (Player p : players) {
            var state = game.data(p);
            if (state.cloakUntil > game.tick || state.stalkUntil > game.tick || p.isInvisible()
                    || p.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            visible.add(p.getUniqueId());
            if (outlines.containsKey(p.getUniqueId())) continue;
            if (team == null) {
                team = Bukkit.getScoreboardManager().getMainScoreboard().registerNewTeam("dod_lms_" + UUID.randomUUID().toString().substring(0, 8));
                team.setColor(ChatColor.GOLD);
            }
            outlines.put(p.getUniqueId(), new Outline(p, team.getScoreboard().getEntryTeam(p.getName()), p.isGlowing()));
            team.addEntry(p.getName());
            p.setGlowing(true);
        }
    }

    void remove(UUID id) {
        var outline = outlines.remove(id);
        if (outline == null) return;
        Player p = outline.player();
        if (team.hasEntry(p.getName())) {
            team.removeEntry(p.getName());
            if (outline.previous() != null && outline.previous().getScoreboard() != null)
                outline.previous().addEntry(p.getName());
        }
        p.setGlowing(outline.wasGlowing());
    }

    void clear() {
        for (UUID id : List.copyOf(outlines.keySet())) remove(id);
        if (team != null) { team.unregister(); team = null; }
        variant = Variant.DEFAULT;
    }
}
