package dev.dieofdeath.paper;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.*;
import java.util.*;

final class Lobby {
    private final Game game;
    private Villager greeter, selector;
    private TextDisplay board;
    private Location previous;
    private long nextPlacement;

    Lobby(Game game) { this.game = game; }

    void update() {
        Location at = game.lobby();
        if (!Objects.equals(previous, at)) {
            clear();
            previous = at;
            nextPlacement = 0;
        }
        if (at == null || !at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        if (game.tick >= nextPlacement && (!valid(greeter) || !valid(selector) || !valid(board))) {
            nextPlacement = game.tick + 200;
            var spots = new ArrayList<Location>();
            for (int x : new int[]{-3, 3, 0, -2, 2}) {
                for (int z : new int[]{2, -2, 3, -3}) {
                    Location candidate = at.clone().add(x, 0, z);
                    if (Game.safe(candidate) && candidate.clone().subtract(0, .1, 0).getBlock().getType().isSolid()
                            && spots.stream().noneMatch(other -> other.distanceSquared(candidate) < 4))
                        spots.add(candidate.setDirection(at.toVector().subtract(candidate.toVector())));
                    if (spots.size() == 3) break;
                }
                if (spots.size() == 3) break;
            }
            if (spots.size() == 3) {
                clear();
                greeter = npc(spots.get(0), "Die of Death • Menu", Villager.Profession.LIBRARIAN);
                selector = npc(spots.get(1), "Scegli il killer", Villager.Profession.ARMORER);
                board = at.getWorld().spawn(spots.get(2).add(0, 1.65, 0), TextDisplay.class, display -> {
                    display.setPersistent(false);
                    display.addScoreboardTag("dod.lobby");
                    display.setBillboard(Display.Billboard.CENTER);
                    display.setLineWidth(240);
                });
            }
        }
        if (valid(board)) {
            boolean killer = (game.tick / 200) % 2 != 0;
            String title = killer ? "Vittorie • Killer" : "Vittorie • Civili";
            var list = game.store.ranking(killer);
            var text = new StringBuilder(title);
            for (int i = 0; i < list.size(); i++)
                text.append('\n').append(i + 1).append(". ").append(list.get(i).name()).append("   ").append(list.get(i).wins());
            if (list.isEmpty()) text.append("\nAncora nessuna vittoria");
            board.text(Component.text(text.toString()));
        }
    }

    private Villager npc(Location at, String name, Villager.Profession profession) {
        return at.getWorld().spawn(at, Villager.class, villager -> {
            villager.setPersistent(false);
            villager.addScoreboardTag("dod.lobby");
            villager.setAI(false);
            villager.setGravity(false);
            villager.setInvulnerable(true);
            villager.setSilent(true);
            villager.setCollidable(false);
            villager.setProfession(profession);
            villager.customName(Component.text(name));
            villager.setCustomNameVisible(true);
        });
    }

    boolean tagged(Entity entity) { return entity.getScoreboardTags().contains("dod.lobby"); }
    boolean known(Entity entity) { return entity.equals(greeter) || entity.equals(selector) || entity.equals(board); }
    void interact(Player player, Entity entity) {
        if (!player.hasPermission("dod.play")) return;
        if (entity.equals(greeter)) game.menus.general(player);
        else if (entity.equals(selector)) {
            if (game.inRound(player)) Game.tell(player, "Scegli il killer tra un round e l’altro.");
            else game.menus.killers(player);
        }
    }
    void clear() {
        if (greeter != null) greeter.remove();
        if (selector != null) selector.remove();
        if (board != null) board.remove();
        greeter = null; selector = null; board = null;
    }
    private boolean valid(Entity entity) { return entity != null && entity.isValid(); }
}
