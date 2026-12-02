package dev.dieofdeath.paper;

import dev.dieofdeath.core.RoundEngine;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import org.mockbukkit.mockbukkit.MockBukkit;

/** Small integration smoke test for startup, joining, a real draft, item ownership and restoration. */
public final class PaperSmokeTest {
    // MockBukkit does not implement Block.isPassable; this fixture models a flat stone floor.
    private static final class ArenaWorld extends org.mockbukkit.mockbukkit.world.WorldMock {
        private final java.util.Map<String, org.mockbukkit.mockbukkit.block.BlockMock> blocks = new java.util.HashMap<>();
        @Override public org.mockbukkit.mockbukkit.block.BlockMock getBlockAt(int x, int y, int z) {
            return blocks.computeIfAbsent(x + ":" + y + ":" + z, key -> new org.mockbukkit.mockbukkit.block.BlockMock(
                    y < 5 ? Material.STONE : Material.AIR, new Location(this, x, y, z)) {
                @Override public boolean isPassable() { return getType().isAir(); }
            });
        }
    }
    private static int assertions;
    private static void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        var server = MockBukkit.mock();
        try {
            var world = new ArenaWorld(); server.addWorld(world);
            var plugin = MockBukkit.load(DieOfDeathPlugin.class);
            check(plugin.isEnabled(), "Plugin enables");
            var field = DieOfDeathPlugin.class.getDeclaredField("game"); field.setAccessible(true);
            Game g = (Game)field.get(plugin);
            plugin.getConfig().set("arena.lobby", new Location(world, 0, 5, 0));
            plugin.getConfig().set("arena.killer", new Location(world, 10, 5, 0));
            plugin.getConfig().set("arena.civilians", java.util.List.of(new Location(world, 20, 5, 0)));
            for (int x : new int[]{0, 10, 20}) { world.getBlockAt(x, 4, 0).setType(Material.STONE); world.getBlockAt(x, 5, 0).setType(Material.AIR); world.getBlockAt(x, 6, 0).setType(Material.AIR); }
            check(g.arenaReady(), "Safe arena recognized");
            var a = server.addPlayer("Killer"); var b = server.addPlayer("Civilian"); var c = server.addPlayer("OtherCivilian");
            a.setGameMode(org.bukkit.GameMode.SURVIVAL); b.setGameMode(org.bukkit.GameMode.SURVIVAL);
            b.getInventory().setItem(4, new ItemStack(Material.DIAMOND, 7));
            Location original = b.getLocation().clone();
            g.evilness.set(a.getUniqueId(), 99);
            check(g.join(a) && g.join(b) && g.join(c), "Players join after original state is saved");
            check(g.recovery.exists(b.getUniqueId()), "Recovery persisted before round");
            check(g.engine.forceStart(), "Round starts"); g.handleEvents();
            check(g.engine.view().state() == RoundEngine.State.DRAFT, "Draft active");
            check(g.data(b).cards.size() == 3 && g.data(b).cards.stream().allMatch(pair -> pair.size() == 2 && pair.get(0) != pair.get(1)), "Three valid pairs offered");
            g.choose(b, 2); check(g.data(b).loadout.equals(g.data(b).cards.get(1)), "Card selection applied");
            for (int i = 0; i < 15; i++) g.engine.tick(); g.handleEvents();
            check(g.alive(a) && g.alive(b), "Players active");
            check("killer".equals(g.itemId(a, a.getInventory().getItem(0))), "Killer gets one bound controller");
            check(g.itemId(b, a.getInventory().getItem(0)) == null, "Cannot use another player's controller");
            check(b.getInventory().getItem(0) != null && b.getInventory().getItem(1) != null, "Both civilian ability items delivered");
            check(g.evilness.get(a.getUniqueId()) == 0, "Killer evilness reset persists");
            g.leave(b);
            check(b.getInventory().getItem(4).getAmount() == 7 && b.getInventory().getItem(4).getType() == Material.DIAMOND, "Original inventory restored");
            check(b.getLocation().equals(original), "Original location restored");
            check(!g.recovery.exists(b.getUniqueId()), "Recovery consumed only after restore");
            check(!b.isInvulnerable() && b.getGameMode() == org.bukkit.GameMode.SURVIVAL, "Original flags restored");
            // Stale on-disk recovery is restored after a simulated interrupted session.
            g.recovery.capture(b); b.getInventory().clear(); g.recover(b);
            check(b.getInventory().getItem(4).getAmount() == 7, "Recovery after interruption");
            g.running = false; g.engine.stop(); g.handleEvents();
            check(a.getGameMode() == org.bukkit.GameMode.SURVIVAL, "Round cleanup restores original game mode");
            g.leave(a); g.leave(c);
            System.out.println("Paper smoke tests passed: " + assertions + " assertions");
        } finally { MockBukkit.unmock(); }
    }
}
