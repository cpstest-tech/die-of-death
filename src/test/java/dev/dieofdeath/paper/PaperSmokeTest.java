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
            // Reproduce a legacy config that references an unloaded world. No Location
            // deserialization may happen while YAML is loaded, and no new world is created.
            var configPath = plugin.getDataFolder().toPath().resolve("config.yml");
            String originalConfig = java.nio.file.Files.readString(configPath);
            String legacyArena = """
                    arena:
                      lobby:
                        ==: org.bukkit.Location
                        world: MissingArena
                        x: 1.5
                        y: 5.0
                        z: 2.5
                        yaw: 225.0
                        pitch: 0.0
                      killer:
                        ==: org.bukkit.Location
                        world: MissingArena
                        x: 10.5
                        y: 5.0
                        z: 2.5
                      civilians:
                        - ==: org.bukkit.Location
                          world: MissingArena
                          x: 20.5
                          y: 5.0
                          z: 2.5
                    """;
            java.nio.file.Files.writeString(configPath, originalConfig.split("\\narena:\\n", 2)[0] + "\n" + legacyArena);
            java.util.List<java.util.logging.LogRecord> errors = new java.util.ArrayList<>();
            var handler = new java.util.logging.Handler() {
                public void publish(java.util.logging.LogRecord record) { if (record.getLevel().intValue() >= java.util.logging.Level.SEVERE.intValue()) errors.add(record); }
                public void flush() { }
                public void close() { }
            };
            server.getLogger().addHandler(handler);
            try { plugin.reloadConfig(); } finally { server.getLogger().removeHandler(handler); }
            check(errors.isEmpty(), "Unloaded world does not log YAML deserialization errors");
            check(g.lobby() == null && !g.arenaReady(), "Unloaded world keeps arena inactive without failing the plugin");
            check(server.getWorld("MissingArena") == null, "Missing worlds are not created or replaced automatically");
            check(plugin.getConfig().getDouble("arena.lobby.x") == 1.5, "Legacy migration preserves coordinates");
            check(java.nio.file.Files.exists(configPath.resolveSibling("config.yml.locations-v1.bak")), "Legacy config is backed up before migration");
            check(!java.nio.file.Files.readString(configPath).contains("==: org.bukkit.Location"), "Legacy eager deserialization markers are removed");
            check(!ArenaLocations.migrate(configPath), "Migration is idempotent");
            check(g.arenaProblem().contains("MissingArena") && g.arenaProblem().contains(world.getName()), "Diagnostic reports missing and loaded world names");
            var lateWorld = new ArenaWorld(); lateWorld.setName("MissingArena"); server.addWorld(lateWorld);
            check(g.lobby().getWorld().equals(lateWorld) && g.arenaReady(), "Locations resolve when a world is loaded later");
            check(g.lobby().getYaw() == 225, "Legacy rotation survives migration");
            server.executeConsole("dod", "world", world.getName());
            check(g.lobby().getWorld().equals(world) && g.killerSpawn().getWorld().equals(world), "Admin world command updates lobby and killer");
            check(g.civilianSpawns().getFirst().getWorld().equals(world), "Admin world command updates civilian spawns");
            check(g.lobby().getX() == 1.5 && g.lobby().getYaw() == 225, "Changing world preserves position and rotation");
            plugin.reloadConfig();
            check(g.arenaReady(), "Plain locations survive save and reload");
            java.nio.file.Files.writeString(configPath, originalConfig); plugin.reloadConfig();
            check(g.media.packInfo().id().equals(Media.PACK_ID), "Stable additive resource pack UUID");
            check(g.media.sha1().matches("[0-9a-f]{40}"), "Build embeds a valid pack SHA-1");
            byte[] packBytes = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("dieofdeath.pack.path")));
            String actualHash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(packBytes));
            check(g.media.sha1().equals(actualHash), "Embedded hash matches the actual ZIP after asset changes");
            check(g.media.url().endsWith("DieOfDeath-Pack-" + plugin.getPluginMeta().getVersion() + ".zip"), "Pack URL matches plugin version");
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
            check(Media.modelId(a.getInventory().getItem(0)).equals("dieofdeath:killer/pursuer_cleave"), "Controller receives selected special model");
            g.abilities.cycle(a);
            check(Media.modelId(a.getInventory().getItem(0)).equals("dieofdeath:killer/pursuer_howl"), "Cycling the controller changes its appearance");
            check(Media.modelId(a.getInventory().getHelmet()).equals("dieofdeath:head/pursuer"), "Killer mask is equipped");
            check(a.getInventory().getHelmet().getItemMeta().getEquippable().getCameraOverlay() == null, "Custom mask has no pumpkin camera overlay");
            check(g.itemId(b, a.getInventory().getItem(0)) == null, "Cannot use another player's controller");
            check(b.getInventory().getItem(0) != null && b.getInventory().getItem(1) != null, "Both civilian ability items delivered");
            for (Ability ability : Ability.values()) {
                ItemStack item = g.abilityItem(b, ability);
                check(Media.modelId(item).equals("dieofdeath:ability/" + ability.id()), "Custom appearance covers " + ability);
                check(!item.getItemMeta().hasItemModel(), "Vanilla item model retained without resource pack: " + ability);
                // MockBukkit 4.116.3 drops CustomModelDataComponent when cloning ItemMeta.
                // Verify the actual component before that mock-only clone, and the durable appearance key after it.
                var prepared = Media.appearance(new ItemStack(ability.item).getItemMeta(), "ability/" + ability.id());
                check(prepared.getCustomModelDataComponent().getStrings().equals(java.util.List.of("dieofdeath:ability/" + ability.id())), "Actual CustomModelData string is assigned: " + ability);
            }
            check(!g.media.loaded(b), "Custom sounds wait for client pack status");
            g.media.status(new org.bukkit.event.player.PlayerResourcePackStatusEvent(b, Media.PACK_ID,
                    org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED));
            check(g.media.loaded(b), "Client success enables custom sounds");
            g.media.cue(b, "event.cycle", Sound.UI_BUTTON_CLICK);
            check(b.getHeardSounds().getLast().getSound().equals("dieofdeath:event.cycle"), "Loaded client hears the namespaced custom effect");
            g.media.status(new org.bukkit.event.player.PlayerResourcePackStatusEvent(b, Media.PACK_ID,
                    org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.DECLINED));
            check(!g.media.loaded(b), "Client decline returns to vanilla sounds");
            g.media.cue(b, "event.cycle", Sound.UI_BUTTON_CLICK);
            check(b.getHeardSounds().getLast().getSound().equals("ui.button.click"), "Declined client hears vanilla fallback");
            g.data(b).loadout = java.util.List.of(Ability.BONUS_PAD, Ability.CARETAKER);
            g.abilities.use(b, Ability.BONUS_PAD);
            for (int i = 0; i < 51; i++) { g.tick++; g.abilities.tick(); }
            var visuals = world.getEntities().stream().filter(org.bukkit.entity.ItemDisplay.class::isInstance)
                    .map(org.bukkit.entity.ItemDisplay.class::cast).toList();
            check(visuals.size() == 1, "Placing CarePad creates one item display");
            check(Media.modelId(visuals.getFirst().getItemStack()).equals("dieofdeath:utility/care_pad"), "CarePad gets its own three dimensional model");
            check(visuals.getFirst().getY() == b.getY() + .5, "Display aligns the pad to ground level");
            check(g.evilness.get(a.getUniqueId()) == 0, "Killer evilness reset persists");
            g.grant(a, Ability.DASH);
            check("dash".equals(g.itemId(a, a.getInventory().getItem(3))), "Admin grant is equipped separately from the killer controller");
            g.data(c).loadout = java.util.List.of(Ability.CARETAKER, Ability.BANANA);
            g.leave(b);
            check(g.lastStand.variant == LastStand.Variant.CARELESS, "LMS is selected from the surviving civilian's deck");
            var lmsStart = g.tick;
            g.lastStand.tick();
            check(c.isGlowing() && a.isGlowing(), "LMS reveals both roles at the start");
            g.data(c).cloakUntil = lmsStart + 180;
            g.lastStand.tick();
            check(!c.isGlowing() && a.isGlowing(), "LMS removes its reveal as soon as the civilian cloaks");
            g.tick = lmsStart + 200;
            g.lastStand.tick();
            check(!c.isGlowing() && !a.isGlowing(), "Both reveals end at ten seconds");
            g.tick = lmsStart + 300;
            g.lastStand.tick();
            check(c.isGlowing() && !a.isGlowing(), "Only the civilian is revealed again after the pause");
            check(world.getEntities().stream().noneMatch(entity -> g.abilities.utility(entity)), "Leaving removes both utility display and hitbox");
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
