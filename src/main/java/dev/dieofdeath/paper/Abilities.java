package dev.dieofdeath.paper;

import dev.dieofdeath.core.Cooldowns;
import dev.dieofdeath.core.RoundEngine;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;
import java.util.*;
import java.util.function.Consumer;
import static dev.dieofdeath.paper.Ability.*;

/** All temporary effects share one scheduler and are cancelled together at round end. */
final class Abilities {
    private final Game g;
    private final Cooldowns cooldowns = new Cooldowns();
    private record Delayed(long at, UUID owner, PlayerState session, int version, Runnable action, boolean interruptible) { }
    private final PriorityQueue<Delayed> delayed = new PriorityQueue<>(Comparator.comparingLong(Delayed::at));
    private enum Kind { BANANA, PAD, CARE_PAD, COMPUTER, WALL, MUSIC, BOT, PUPPET }
    private static final class Utility {
        final UUID owner; final Kind kind; final ArmorStand entity; final long expires;
        ItemDisplay visual;
        int health, beeps; long nextTrigger; final Map<UUID, Long> touched = new HashMap<>();
        Utility(Player p, Kind kind, ArmorStand entity, long expires, int health) {
            owner = p.getUniqueId(); this.kind = kind; this.entity = entity; this.expires = expires; this.health = health;
        }
    }
    private static final class Shot {
        final Player owner; final PlayerState session; Location location; final Vector velocity;
        final double radius; final Particle particle; final Consumer<Location> impact;
        int life = 60;
        Shot(Player p, PlayerState session, Location location, Vector velocity, double radius, Particle particle, Consumer<Location> impact) {
            owner = p; this.session = session; this.location = location; this.velocity = velocity;
            this.radius = radius; this.particle = particle; this.impact = impact;
        }
    }
    private record HarkenField(Player owner, Location center, long expires, double radius, Ability ability,
                               Map<UUID, Long> nextHit) { }
    private final List<HarkenField> harkenFields = new ArrayList<>();
    private final List<Utility> utilities = new ArrayList<>();
    private final List<Shot> shots = new ArrayList<>();
    Abilities(Game game) { g = game; }
    String cooldownLabel(Player p, Ability a) {
        long left = cooldowns.remaining(p.getUniqueId(), a.id(), g.tick);
        return left == 0 ? (a == REVOLVER && !g.data(p).loaded ? "reload" : "ready") : String.format(Locale.ROOT, "%.1fs", left / 20.0);
    }
    void cycle(Player p) {
        if (!g.alive(p) || !g.killer(p)) return;
        var s = g.data(p); s.selected = (s.selected + 1) % s.killer.specials.size();
        p.getInventory().setItem(0, g.killerItem(p));
        Game.tell(p, s.special(g.tick).label + " selected.");
        g.media.cue(p, "event.cycle", Sound.UI_BUTTON_CLICK);
    }
    void primary(Player p) { if (g.alive(p) && g.killer(p)) use(p, g.data(p).primary(g.tick)); }
    void special(Player p) { if (g.alive(p) && g.killer(p)) use(p, g.data(p).special(g.tick)); }
    void use(Player p, Ability a) {
        if (!g.alive(p)) return;
        var s = g.data(p);
        boolean killer = g.killer(p);
        if (s == null || g.engine.preparingLastMan()) return;
        if (!s.granted.contains(a) && !(killer ? a == s.primary(g.tick) || a == s.special(g.tick) : s.loadout.contains(a))) return;
        if (a == STALK && s.stalkUntil > g.tick) { uncloak(p, true); s.rootUntil = g.tick + 40; s.lockUntil = g.tick + 40; return; }
        if (s.stunUntil > g.tick || s.lockUntil > g.tick || s.stalkUntil > g.tick) return;
        if (a == RIFT && owned(p, Kind.COMPUTER).isEmpty()) { Game.tell(p, "Place a computer first."); return; }
        if (a == IMMOLATE && (p.getHealth() <= 20 || s.enragedUntil > g.tick)) { Game.tell(p, "Need more than 20 HP and must not be enraged."); return; }
        if (a == COPYWRITE && owned(p, Kind.MUSIC).size() >= 2) { Game.tell(p, "Repurpose an existing music box first (limit 2)."); return; }
        if (!cooldowns.use(p.getUniqueId(), a.id(), g.tick, duration(p, a))) return;
        g.media.at(p.getLocation(), "ability." + a.id(), Sound.UI_BUTTON_CLICK, .65f, 1);
        if (!killer && (a == PUNCH || a == REVOLVER && s.loaded || a == TAUNT))
            for (Player harken : g.enemies(p)) noise(harken, 5, p.getUniqueId());
        switch (a) {
            case ADRENALINE -> {
                s.lockUntil = g.tick + 210; effect(p, PotionEffectType.SPEED, 120, 2);
                for (Player ally : allies(p)) reveal(ally, p, 120);
                later(p, 120, () -> { s.rootUntil = g.tick + 50; effect(p, PotionEffectType.SLOWNESS, 90, 2); }, false);
                if (nearest(p, g.enemies(p), 12) != null) g.award(p, "successful-support");
            }
            case BANANA -> {
                if (showtime() && !killer) {
                    shoot(p, 2.8, .35, Particle.CRIT, at -> {
                        for (Player victim : near(at, g.enemies(p), 2)) {
                            damage(p, victim, 4);
                            if (g.alive(victim)) victim.setVelocity(p.getLocation().getDirection().multiply(.7).setY(.35));
                        }
                        if (g.alive(p) && distance(at, p.getLocation()) < 2) p.setVelocity(new Vector(0, .4, 0));
                    });
                    break;
                }
                s.lockUntil = g.tick + 40; effect(p, PotionEffectType.SLOWNESS, 40, 2);
                later(p, 40, () -> place(p, Kind.BANANA, ground(p, 6), 460, 1, Material.YELLOW_DYE), true);
            }
            case BLOCK -> { s.blockUntil = g.tick + 40; effect(p, PotionEffectType.SLOWNESS, 40, 1); }
            case BONUS_PAD -> {
                s.rootUntil = g.tick + 50; s.lockUntil = g.tick + 70;
                later(p, 50, () -> {
                    boolean care = s.loadout.contains(CARETAKER) || s.granted.contains(CARETAKER);
                    place(p, care ? Kind.CARE_PAD : Kind.PAD, p.getLocation(), care ? 600 : 800, 2,
                            care ? Material.LIME_CONCRETE : Material.YELLOW_CONCRETE);
                }, true);
            }
            case CARETAKER -> {
                effect(p, PotionEffectType.SLOWNESS, 15, 2); s.lockUntil = g.tick + 15;
                later(p, 10, () -> {
                    boolean helped = false;
                    for (Player ally : allies(p)) {
                        if (ally.equals(p) || distance(p.getLocation(), ally.getLocation()) > 5 || !inFront(p, ally, -.1)) continue;
                        double actual = heal(ally, 2); regen(p, ally, 2, 5);
                        helped |= actual > 0;
                    }
                    if (helped) g.award(p, "successful-support");
                    particles(p.getLocation().add(p.getLocation().getDirection().multiply(2)), Particle.HEART, 12);
                }, true);
            }
            case CLOAK -> {
                s.lockUntil = g.tick + 170; effect(p, PotionEffectType.SLOWNESS, 30, 1);
                later(p, 30, () -> {
                    s.cloakUntil = g.tick + 100; hide(p);
                    later(p, 100, () -> { uncloak(p, false); s.rootUntil = g.tick + 40; }, false);
                }, true);
            }
            case DASH -> { s.stamina = Math.max(0, s.stamina - 35); s.sprintReady = g.tick + 40; dash(p, 1.5); }
            case HOTDOG -> {
                s.lockUntil = g.tick + 60; effect(p, PotionEffectType.SLOWNESS, 60, 3);
                later(p, 60, () -> {
                    var attribute = Objects.requireNonNull(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH));
                    if (attribute.getBaseValue() < 40) attribute.setBaseValue(Math.min(40, attribute.getBaseValue() + 1));
                    heal(p, 3);
                    s.maxStamina = Math.max(0, s.maxStamina - 5); s.stamina = Math.min(s.stamina, s.maxStamina);
                    g.media.at(p.getLocation(), "ability.hotdog", Sound.ENTITY_PLAYER_BURP, .7f, 1);
                }, true);
            }
            case PUNCH -> {
                s.lockUntil = g.tick + 20; effect(p, PotionEffectType.SLOWNESS, 20, 3);
                later(p, 15, () -> {
                    Player victim = aimed(p, 3.2, .65);
                    if (victim == null) { s.rootUntil = g.tick + 20; return; }
                    if (damage(p, victim, 5)) stunByCivilian(p, victim, 60);
                }, true);
            }
            case REVOLVER -> {
                if (!s.loaded) {
                    s.rootUntil = g.tick + 60; s.lockUntil = g.tick + 60;
                    later(p, 60, () -> { s.loaded = true; Game.tell(p, "Revolver reloaded."); g.media.cue(p, "event.reload", Sound.ITEM_ARMOR_EQUIP_IRON); }, true);
                } else {
                    boolean showdown = showdown() && !killer; s.loaded = showdown; s.lockUntil = g.tick + 40;
                    effect(p, PotionEffectType.SLOWNESS, 20, 2);
                    later(p, 20, () -> shoot(p, 2.5, .15, Particle.CRIT, at -> {
                        for (Player victim : near(at, g.enemies(p), 2)) {
                            if (damage(p, victim, showdown ? 25 : 10)) {
                                stunByCivilian(p, victim, 40);
                                if (s.loadout.contains(CARETAKER) || s.granted.contains(CARETAKER)) heal(p, 2);
                            }
                        }
                    }), true);
                }
            }
            case TAUNT -> {
                Player target = nearest(p, g.enemies(p), 5);
                g.media.at(p.getLocation(), "ability.taunt", Sound.ENTITY_VILLAGER_NO, 1, 1.8f);
                if (target == null) { s.rootUntil = g.tick + 40; s.lockUntil = g.tick + 40; }
                else {
                    s.shieldUntil = g.tick + 40;
                    for (Player ally : allies(p)) reveal(ally, target, 100);
                    reveal(target, p, 100); effect(target, PotionEffectType.SLOWNESS, 40, 0);
                    g.data(target).tauntUntil = g.tick + 100;
                    g.award(p, "successful-support");
                }
            }
            case SWING, STAB -> {
                Player target = aimed(p, a == STAB ? 3.6 : 3.2, .4);
                if (target != null && damage(p, target, g.plugin.getConfig().getDouble("combat.swing-damage", 4)) && a == STAB)
                    mark(p, target);
                particles(p.getEyeLocation().add(p.getLocation().getDirection()), Particle.SWEEP_ATTACK, 1);
            }
            case CLEAVE -> {
                s.rootUntil = g.tick + 12; s.lockUntil = g.tick + 45;
                later(p, 12, () -> {
                    dash(p, 1.2);
                    later(p, 4, () -> {
                        Player target = aimed(p, 4, .8);
                        if (target != null && damage(p, target, 4)) { bleed(p, target, 2, 5); reveal(p, target, 100); }
                        s.rootUntil = g.tick + 25;
                    }, true);
                }, true);
            }
            case HOWL -> {
                s.rootUntil = g.tick + 40; s.lockUntil = g.tick + 40;
                for (int delay = 0; delay < 40; delay += 4) later(p, delay, () ->
                        p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1.1, 0), 16,
                                .65, .5, .65, 0, new Particle.DustOptions(Color.fromRGB(0x174d27), 1.4f)), true);
                later(p, 40, () -> {
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 55,
                            2, .6, 2, 0, new Particle.DustOptions(Color.fromRGB(0x174d27), 1.6f));
                    for (Player target : near(p.getLocation(), g.enemies(p), 32)) effect(target, PotionEffectType.SLOWNESS, 120, 1);
                    g.media.at(p.getLocation(), "ability.howl", Sound.ENTITY_WOLF_GROWL, 2, .5f);
                }, true);
            }
            case STALK -> {
                s.rootUntil = g.tick + 40; s.lockUntil = g.tick + 40;
                later(p, 40, () -> {
                    s.stalkUntil = g.tick + 120; hide(p); effect(p, PotionEffectType.SPEED, 120, 2);
                    for (Player target : g.enemies(p)) reveal(p, target, 120);
                    later(p, 120, () -> { uncloak(p, true); s.rootUntil = g.tick + 40; s.lockUntil = g.tick + 40; }, false);
                }, true);
            }
            case FIREWALL_BYPASS -> {
                var existing = owned(p, Kind.COMPUTER); if (existing.size() >= 5) remove(existing.getFirst());
                place(p, Kind.COMPUTER, ground(p, 2), 3600, 3, Material.OBSERVER);
            }
            case BOLT -> {
                s.rootUntil = g.tick + 12; s.lockUntil = g.tick + 12;
                later(p, 12, () -> charge(p, 40, new HashSet<>()), true);
            }
            case RIFT -> {
                Player target = nearest(p, g.enemies(p), Double.MAX_VALUE);
                var computer = owned(p, Kind.COMPUTER).stream().min(Comparator.comparingDouble(u ->
                        distance(u.entity.getLocation(), target == null ? p.getLocation() : target.getLocation()))).orElseThrow();
                s.riftTarget = computer.entity.getUniqueId();
                Location destination = computer.entity.getLocation(); s.rootUntil = g.tick + 20; s.lockUntil = g.tick + 20;
                later(p, 20, () -> {
                    s.riftTarget = null;
                    if (!utilities.contains(computer) || !Game.safe(destination)) return;
                    remove(computer); p.teleport(destination); effect(p, PotionEffectType.SPEED, 80, 2);
                    s.immuneUntil = g.tick + 30;
                    for (Player victim : near(destination, g.enemies(p), 4)) bleed(p, victim, 2, 5);
                }, true);
            }
            case IMPLEMENT -> {
                effect(p, PotionEffectType.SLOWNESS, 40, 2); s.lockUntil = g.tick + 30;
                later(p, 30, () -> {
                    var old = owned(p, Kind.WALL); if (old.size() >= 9) old.stream().limit(3).toList().forEach(this::remove);
                    Vector forward = facing(p.getBodyYaw()).multiply(2.5);
                    Vector side = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
                    for (int i = -1; i <= 1; i++) place(p, Kind.WALL, p.getLocation().add(forward).add(side.clone().multiply(i)), 500, 4, Material.BRICKS, p.getBodyYaw());
                }, true);
            }
            case COPYWRITE -> {
                float yaw = p.getBodyYaw();
                place(p, Kind.MUSIC, floor(p.getLocation().add(facing(yaw).multiply(2))), 3600, 6, Material.JUKEBOX, yaw);
            }
            case REPURPOSE -> repurpose(p);
            case EJECT -> {
                effect(p, PotionEffectType.SLOWNESS, 10, 3);
                later(p, 10, () -> shoot(p, showdown() ? 1.9 : 1.4, .3, Particle.FLAME, at -> explosion(p, at, 3, 5)), true);
            }
            case FLIGHT -> {
                s.rootUntil = g.tick + 20; s.lockUntil = g.tick + 20;
                later(p, 20, () -> { s.flightStart = g.tick; s.flightUntil = g.tick + 90; }, true);
            }
            case DEPLOY -> {
                s.rootUntil = g.tick + 60; s.lockUntil = g.tick + 60;
                later(p, 60, () -> {
                    var old = owned(p, Kind.BOT); if (old.size() >= 3) remove(old.getFirst());
                    var bot = place(p, Kind.BOT, p.getLocation(), 700, 3, Material.DISPENSER);
                    if (bot != null) bot.nextTrigger = g.tick + 30;
                }, true);
            }
            case DETONATE -> {
                s.rootUntil = g.tick + 20; s.lockUntil = g.tick + 20;
                later(p, 20, () -> {
                    s.detonateUntil = g.tick + 100; s.immuneUntil = g.tick + 120;
                    effect(p, PotionEffectType.SPEED, 100, 2);
                    later(p, 100, () -> {
                        s.detonateUntil = 0; explosion(p, p.getLocation(), 5, 6);
                        selfDamage(p, 15); s.rootUntil = g.tick + 20;
                    }, false);
                }, true);
            }
            case REPRESS -> {
                s.lockUntil = g.tick + 25;
                later(p, 20, () -> {
                    s.immuneUntil = Math.max(s.immuneUntil, g.tick + 20);
                    harkenFields.add(new HarkenField(p, p.getLocation(), g.tick + 160, 6, REPRESS, new HashMap<>()));
                }, true);
            }
            case PUMMEL, TANGLE -> {
                s.lockUntil = g.tick + 36;
                later(p, 16, () -> {
                    Player target = a == PUMMEL ? aimed(p, 2.8, .55) : null;
                    if (target != null) {
                        if (damage(p, target, target.getUniqueId().equals(s.lastNoiseSource) ? 12 : 7) && g.alive(target)) {
                            stun(target, 30);
                            target.setVelocity(facing(p.getLocation().getYaw()).multiply(.8).setY(.2));
                        }
                    } else shoot(p, 1.55, .4, Particle.END_ROD, at -> {
                        Player hit = near(at, g.enemies(p), 1.3).stream()
                                .filter(victim -> victim.hasLineOfSight(p)).findFirst().orElse(null);
                        if (hit == null || !damage(p, hit, 3) || !g.alive(hit)) return;
                        var victim = g.data(hit);
                        victim.tetherUntil = g.tick + 60;
                        victim.tetherOwner = p.getUniqueId();
                    });
                }, true);
            }
            case AGITATION, LIGHT_PIERCER -> {
                s.lockUntil = g.tick + 35;
                boolean piercer = a == LIGHT_PIERCER;
                int count = piercer ? 15 : 10;
                Map<UUID, Long> nextHit = new HashMap<>();
                Location origin = p.getLocation();
                for (int i = 0; i < count; i++) {
                    double distance = 1.4 + i * .85;
                    later(p, 15 + i, () -> {
                        s.immuneUntil = Math.max(s.immuneUntil, g.tick + 2);
                        Vector heading = facing(p.getLocation().getYaw());
                        if (origin.getWorld().rayTraceBlocks(origin.clone().add(0, .8, 0), heading, distance,
                                FluidCollisionMode.NEVER, true) != null) return;
                        Location point = floor(origin.clone().add(heading.multiply(distance)));
                        if (point != null) harkenFields.add(new HarkenField(p, point, g.tick + 70,
                                piercer ? 1.5 : 1.15, a, nextHit));
                    }, true);
                }
            }
            case IMMOLATE -> {
                s.rootUntil = g.tick + 40; s.lockUntil = g.tick + 40;
                later(p, 20, () -> {
                    selfDamage(p, 16); if (!g.alive(p)) return;
                    bleed(p, p, 4, 5); noise(p, 15); effect(p, PotionEffectType.SPEED, 100, 2);
                    for (Player target : g.enemies(p)) reveal(p, target, 60);
                }, true);
            }
        }
    }
    private long duration(Player p, Ability a) {
        if (showdown() && !g.killer(p) && a == REVOLVER) return 20;
        if (showtime() && !g.killer(p) && a == BANANA) return 20;
        double seconds = g.plugin.getConfig().getDouble("abilities." + a.id() + ".cooldown", a.cooldown);
        return Math.max(1, Math.round(seconds * 20));
    }
    private void later(Player p, int ticks, Runnable action, boolean interruptible) {
        delayed.add(new Delayed(g.tick + ticks, p.getUniqueId(), g.data(p), g.data(p).interruptVersion, action, interruptible));
    }
    void tick() {
        while (!delayed.isEmpty() && delayed.peek().at <= g.tick) {
            var task = delayed.poll(); Player p = Bukkit.getPlayer(task.owner);
            if (p != null && g.alive(p) && g.data(p) == task.session
                    && (!task.interruptible || task.session.stunUntil <= g.tick && task.version == task.session.interruptVersion)) task.action.run();
        }
        for (Player p : g.alive(RoundEngine.Role.KILLER)) updatePlayer(p);
        for (Player p : g.alive(RoundEngine.Role.CIVILIAN)) updatePlayer(p);
        updateShots();
        if (g.tick % 5 == 0) {
            for (Utility u : List.copyOf(utilities)) updateUtility(u);
            updateHarkenFields();
        }
    }
    private void updateHarkenFields() {
        harkenFields.removeIf(field -> field.expires() <= g.tick || !g.alive(field.owner()));
        for (HarkenField field : List.copyOf(harkenFields)) {
            if (!g.alive(field.owner())) continue;
            Location center = field.center();
            boolean repress = field.ability() == REPRESS;
            if (repress) {
                for (int i = 0; i < 20; i++) {
                    double angle = i * Math.PI / 10;
                    particles(center.clone().add(Math.cos(angle) * field.radius(), .2, Math.sin(angle) * field.radius()), Particle.WAX_ON, 1);
                }
            } else particles(center.clone().add(0, .65, 0), Particle.END_ROD, 3);
            for (Player target : near(center, g.enemies(field.owner()), field.radius())) {
                UUID id = target.getUniqueId();
                if (field.nextHit().getOrDefault(id, 0L) > g.tick) continue;
                field.nextHit().put(id, g.tick + (repress ? 20 : 10));
                if (repress) {
                    mark(field.owner(), target);
                    heal(field.owner(), .6);
                } else if (damage(field.owner(), target, field.ability() == LIGHT_PIERCER ? 2 : 1.5) && g.alive(target)) {
                    effect(target, PotionEffectType.SLOWNESS, 14, 0);
                    if (field.ability() == AGITATION) mark(field.owner(), target);
                }
            }
        }
    }
    private void updatePlayer(Player p) {
        var s = g.data(p); if (s == null) return;
        if (s.stunUntil > g.tick || s.rootUntil > g.tick || s.stamina <= 0) {
            if (s.stamina <= 0 && p.isSprinting()) s.sprintReady = Math.max(s.sprintReady, g.tick + 20);
            p.setSprinting(false);
        }
        if (p.isSprinting() && s.stunUntil <= g.tick && s.rootUntil <= g.tick) {
            s.stamina = Math.max(0, s.stamina - .45); s.sprintReady = g.tick + 25;
        } else if (g.tick >= s.sprintReady && s.detonateUntil <= g.tick) s.stamina = Math.min(s.maxStamina, s.stamina + .7);
        if (s.cloakUntil != 0 && s.cloakUntil <= g.tick) uncloak(p, false);
        if (s.stalkUntil != 0 && s.stalkUntil <= g.tick) uncloak(p, true);
        if (s.flightUntil > g.tick) {
            if (s.stunUntil > g.tick) s.flightUntil = 0;
            else {
                Vector horizontal = horizontal(p.getLocation().getDirection()).multiply(.35);
                double up = g.tick - s.flightStart < 30 ? .28 : -.18;
                Vector velocity = horizontal.setY(up);
                if (!p.getLocation().add(velocity.clone().multiply(2)).getBlock().isPassable() || (g.tick - s.flightStart > 35 && p.isOnGround())) {
                    s.flightUntil = 0; s.rootUntil = g.tick + 20;
                } else p.setVelocity(velocity);
            }
        }
        if (s.detonateUntil > g.tick && g.tick % 20 == 0) {
            particles(p.getLocation(), Particle.SMOKE, 10); g.media.at(p.getLocation(), "event.bot_beep", Sound.BLOCK_NOTE_BLOCK_PLING, 1, 1.5f);
        }
        if (s.tetherUntil > g.tick) {
            Player owner = Bukkit.getPlayer(s.tetherOwner);
            if (owner == null || !g.alive(owner)) s.tetherUntil = 0;
            else if (distance(p.getLocation(), owner.getLocation()) > 16 || !p.hasLineOfSight(owner)) {
                s.tetherUntil = 0; noise(owner, 5);
            } else if (g.tick % 10 == 0) {
                Vector pull = owner.getLocation().toVector().subtract(p.getLocation().toVector());
                if (pull.lengthSquared() > 25) p.setVelocity(pull.normalize().multiply(.25).setY(.1));
                beam(p.getLocation().add(0, 1, 0), owner.getEyeLocation(), Particle.END_ROD);
            }
        }
        if (g.killer(p) && s.killer == Killer.HARKEN && g.tick % 20 == 0) {
            if (s.enragedUntil > g.tick) effect(p, PotionEffectType.SPEED, 30, 1);
            else if (s.enragedUntil != 0) {
                s.enragedUntil = 0; s.noise = 0;
                p.getInventory().setItem(0, g.killerItem(p));
            } else {
                var enemies = g.enemies(p);
                for (Player target : enemies) {
                    var victim = g.data(target);
                    if (victim.noisyUntil > g.tick && p.getUniqueId().equals(victim.markOwner))
                        noise(p, 5.0 / enemies.size(), target.getUniqueId());
                }
            }
        }
        if (g.killer(p) && s.killer == Killer.BADWARE && g.tick % 5 == 0) {
            Utility pc = (s.riftTarget == null || s.lockUntil <= g.tick ? nearbyComputer(p)
                    : owned(p, Kind.COMPUTER).stream().filter(u -> u.entity.getUniqueId().equals(s.riftTarget)).findFirst()).orElse(null);
            if (pc != null) {
                if (distance(pc.entity.getLocation(), p.getLocation()) < 8) effect(p, PotionEffectType.SPEED, 20, 1);
                if (sameWorld(p.getLocation(), pc.entity.getLocation()))
                    beam(p.getLocation().add(0, .8, 0), pc.entity.getLocation().add(0, .75, 0), Particle.WAX_ON);
            }
        }
        if (g.tick % 20 == 0 && s.tauntUntil > g.tick) p.sendTitle("§dHA HA!", "Taunted", 0, 15, 0);
    }
    boolean blocksMovement(Player p, Location to) {
        var s = g.data(p);
        if (s == null || !g.alive(p)) return false;
        if (s.rootUntil > g.tick || s.stunUntil > g.tick) return true;
        if (!g.killer(p) && s.cloakUntil <= g.tick) {
            return utilities.stream().anyMatch(u -> u.kind == Kind.WALL && sameWorld(to, u.entity.getLocation())
                    && Math.abs(to.getY() - u.entity.getLocation().getY()) < 1.8 && horizontalDistance(to, u.entity.getLocation()) < .8);
        }
        return false;
    }
    boolean damage(Player source, Player victim, double amount) {
        if (g.engine.preparingLastMan() || !g.alive(victim) || (source != null && !source.equals(victim) && (!g.alive(source) || g.killer(source) == g.killer(victim)))) return false;
        var s = g.data(victim);
        if (s.shieldUntil > g.tick) return false;
        if (s.blockUntil > g.tick) {
            s.blockUntil = 0; heal(victim, 2); effect(victim, PotionEffectType.SPEED, 30, 1);
            g.media.at(victim.getLocation(), "event.block_success", Sound.ITEM_SHIELD_BLOCK, .8f, 1);
            if (source != null && !source.equals(victim) && distance(source.getLocation(), victim.getLocation()) <= 8) g.data(source).lockUntil = g.tick + 40;
            if (!g.killer(victim)) g.award(victim, "successful-support");
            return false;
        }
        if (source != null && s.noisyUntil > g.tick && source.getUniqueId().equals(s.markOwner)) amount *= 1.25;
        if (source != null && g.data(source) != null && g.data(source).enragedUntil > g.tick) amount *= 1.2;
        if (amount <= 0) return false;
        if (source != null && !source.equals(victim)) {
            for (Utility pad : List.copyOf(utilities))
                if (pad.owner.equals(victim.getUniqueId()) && (pad.kind == Kind.PAD || pad.kind == Kind.CARE_PAD)) remove(pad);
        }
        if (s.cloakUntil > g.tick) uncloak(victim, false);
        double remaining = victim.getHealth() - amount;
        victim.playHurtAnimation(0); g.media.at(victim.getLocation(), "event.hit", Sound.ENTITY_PLAYER_HURT, .7f, 1);
        if (remaining <= 0) g.eliminate(victim); else victim.setHealth(Math.min(remaining, victim.getMaxHealth()));
        return true;
    }
    void environmentalDamage(Player victim, double amount) { damage(null, victim, amount); }
    private void selfDamage(Player p, double damage) { damage(p, p, damage); }
    private double heal(Player p, double amount) {
        if (!g.alive(p)) return 0;
        double previous = p.getHealth(); p.setHealth(Math.min(p.getMaxHealth(), previous + amount));
        if (p.getHealth() > previous) {
            particles(p.getLocation().add(0, 1, 0), Particle.HEART, 3);
            g.media.at(p.getLocation(), "event.heal", Sound.ENTITY_EXPERIENCE_ORB_PICKUP, .35f, 1);
        }
        return p.getHealth() - previous;
    }
    private void regen(Player source, Player target, double total, int seconds) {
        var targetSession = g.data(target);
        for (int i = 1; i <= seconds; i++) later(source, i * 20, () -> {
            if (g.data(target) == targetSession) heal(target, total / seconds);
        }, false);
    }
    private void bleed(Player source, Player target, double total, int seconds) {
        var targetSession = g.data(target);
        for (int i = 1; i <= seconds; i++) later(source, i * 20, () -> {
            if (g.data(target) != targetSession || !g.alive(target)) return;
            damage(source, target, Math.min(total / seconds, Math.max(0, target.getHealth() - .2)));
            particles(target.getLocation().add(0, 1, 0), Particle.DAMAGE_INDICATOR, 2);
        }, false);
    }
    private void stunByCivilian(Player source, Player victim, int ticks) {
        if (stun(victim, ticks)) g.award(source, "successful-stun");
    }
    private boolean stun(Player p, int ticks) {
        if (!g.alive(p)) return false;
        var s = g.data(p); if (s.immuneUntil > g.tick || s.stunUntil > g.tick) return false;
        s.stunUntil = g.tick + ticks;
        s.interruptVersion++;
        s.immuneUntil = s.stunUntil + Math.round(g.plugin.getConfig().getDouble("combat.stun-immunity-seconds", 3) * 20);
        s.flightUntil = 0; uncloak(p, true); p.setVelocity(new Vector());
        g.media.at(p.getLocation(), "event.stun", Sound.BLOCK_ANVIL_LAND, .5f, 1);
        return true;
    }
    private void effect(Player p, PotionEffectType effect, int duration, int amplifier) {
        if (g.alive(p)) p.addPotionEffect(new PotionEffect(effect, duration, amplifier, false, false, true));
    }
    private void dash(Player p, double force) { p.setVelocity(horizontal(p.getLocation().getDirection()).multiply(force).setY(.14)); }
    private Optional<Utility> nearbyComputer(Player p) {
        return owned(p, Kind.COMPUTER).stream().filter(u -> distance(u.entity.getLocation(), p.getLocation()) < 8)
                .min(Comparator.comparingDouble(u -> distance(u.entity.getLocation(), p.getLocation())));
    }
    private void charge(Player p, int remaining, Set<UUID> connected) {
        if (remaining <= 0 || !g.alive(p) || g.data(p).stunUntil > g.tick) return;
        Vector direction = facing(p.getLocation().getYaw());
        Location ahead = p.getLocation().add(direction.clone().multiply(.6));
        if (!Game.safe(ahead)) {
            p.setVelocity(new Vector(0, Math.min(0, p.getVelocity().getY()), 0));
            return;
        }
        Utility pc = nearbyComputer(p).orElse(null);
        int next = remaining - 1 + (pc != null && connected.add(pc.entity.getUniqueId()) ? 20 : 0);
        p.setSprinting(true);
        p.setVelocity(direction.clone().multiply(.55).setY(Math.min(0, p.getVelocity().getY())));
        Player target = aimed(p, p.getLocation().add(0, 1.1, 0), direction, 2.5, .7);
        if (target != null && damage(p, target, pc == null ? 5 : 7)) {
            stun(target, 30);
            if (g.alive(target)) target.setVelocity(direction.multiply(1.1).setY(.35));
            g.data(p).rootUntil = g.tick + 35;
        } else {
            g.data(p).lockUntil = g.tick + 2;
            later(p, 1, () -> charge(p, next, connected), true);
        }
    }
    private void mark(Player source, Player victim) {
        var state = g.data(victim);
        state.noisyUntil = g.tick + 160;
        state.markOwner = source.getUniqueId();
    }
    private void beam(Location from, Location to, Particle particle) {
        Vector path = to.toVector().subtract(from.toVector());
        int points = Math.max(1, Math.min(40, (int) (path.length() * 2)));
        for (int i = 1; i <= points; i++)
            from.getWorld().spawnParticle(particle, from.clone().add(path.clone().multiply((double) i / points)), 1, 0, 0, 0, 0);
    }
    private void noise(Player p, double value) { noise(p, value, null); }
    private void noise(Player p, double value, UUID civilian) {
        if (!g.alive(p)) return;
        var s = g.data(p); if (s.killer != Killer.HARKEN || !g.killer(p)) return;
        if (s.enragedUntil > g.tick) return;
        s.noise = Math.min(100, s.noise + value);
        if (civilian != null && value > 0) s.lastNoiseSource = civilian;
    }
    void enrage(Player p) {
        if (!g.alive(p) || !g.killer(p) || g.engine.preparingLastMan()) return;
        var s = g.data(p);
        if (s.killer != Killer.HARKEN || s.enragedUntil > g.tick || s.lockUntil > g.tick || s.stunUntil > g.tick) return;
        if (s.noise < 35) { Game.tell(p, "Enrage richiede almeno 35 Noise."); return; }
        s.enragedUntil = g.tick + (long) (s.noise * 6);
        s.rootUntil = g.tick + 25; s.lockUntil = g.tick + 25;
        p.getInventory().setItem(0, g.killerItem(p));
        g.announce("Harken is ENRAGED!");
        g.media.broadcast("event.enrage", Sound.ENTITY_ENDER_DRAGON_GROWL);
    }
    private void hide(Player p) {
        if (!g.alive(p)) return;
        g.lastStand.remove(p.getUniqueId());
        effect(p, PotionEffectType.INVISIBILITY, 140, 0);
        for (Player viewer : g.enemies(p)) viewer.hidePlayer(g.plugin, p);
    }
    private void uncloak(Player p, boolean stalk) {
        var s = g.data(p); if (s == null) return;
        if (stalk) s.stalkUntil = 0; else s.cloakUntil = 0;
        if (s.stalkUntil == 0 && s.cloakUntil == 0) {
            for (Player viewer : Bukkit.getOnlinePlayers()) viewer.showPlayer(g.plugin, p);
            p.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
    }
    private void reveal(Player viewer, Player target, int ticks) {
        for (int i = 0; i < ticks; i += 10) later(viewer, i, () -> {
            if (g.alive(target) && sameWorld(viewer.getLocation(), target.getLocation()) && viewer.canSee(target) && !target.isInvisible() && !target.hasPotionEffect(PotionEffectType.INVISIBILITY))
                viewer.spawnParticle(Particle.END_ROD, target.getLocation().add(0, 1.5, 0), 4, .2, .5, .2, 0);
        }, false);
    }
    private Utility place(Player p, Kind kind, Location location, int ticks, int hp, Material material) {
        return place(p, kind, location, ticks, hp, material, 0);
    }
    private Utility place(Player p, Kind kind, Location location, int ticks, int hp, Material material, float yaw) {
        if (location == null || !Game.safe(location)) { Game.tell(p, "No clear space to place this utility."); return null; }
        location.setYaw(yaw);
        location.setPitch(0);
        ArmorStand entity = location.getWorld().spawn(location, ArmorStand.class, stand -> {
            stand.setPersistent(false); stand.setVisible(false); stand.setGravity(false); stand.setSmall(kind != Kind.WALL);
            stand.setBasePlate(false); stand.setArms(false); stand.setInvulnerable(false); stand.setSilent(true);
            stand.addScoreboardTag("dod.utility");
            // The stand supplies a hitbox; the ItemDisplay positions the model at ground level.
            stand.customName(Component.text(kind.name().replace('_', ' '))); stand.setCustomNameVisible(true);
        });
        var u = new Utility(p, kind, entity, g.tick + ticks, hp);
        String model = switch (kind) {
            case BANANA -> "banana"; case PAD -> "pad"; case CARE_PAD -> "care_pad"; case COMPUTER -> "computer";
            case WALL -> "wall"; case MUSIC -> "music"; case BOT -> "bot"; case PUPPET -> "puppet";
        };
        try {
            u.visual = location.getWorld().spawn(location.clone().add(0, kind == Kind.WALL ? 1 : .5, 0), ItemDisplay.class, display -> {
                display.setPersistent(false); display.addScoreboardTag("dod.utility");
                display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                display.setItemStack(Media.model(new ItemStack(material), "utility/" + model));
                float height = kind == Kind.WALL ? 2 : 1;
                display.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(),
                        new org.joml.Vector3f(1, height, 1), new org.joml.Quaternionf()));
            });
        } catch (RuntimeException error) { entity.remove(); throw error; }
        utilities.add(u); return u;
    }
    private void remove(Utility u) { utilities.remove(u); u.entity.remove(); if (u.visual != null) u.visual.remove(); }
    private List<Utility> owned(Player p, Kind kind) {
        return utilities.stream().filter(u -> u.owner.equals(p.getUniqueId()) && u.kind == kind && u.entity.isValid()).toList();
    }
    boolean utility(Entity entity) { return entity.getScoreboardTags().contains("dod.utility"); }
    boolean knownUtility(Entity entity) { return utilities.stream().anyMatch(u -> u.entity.getUniqueId().equals(entity.getUniqueId()) || u.visual != null && u.visual.getUniqueId().equals(entity.getUniqueId())); }
    void hitUtility(Player p, Entity entity) {
        var u = utilities.stream().filter(it -> it.entity.getUniqueId().equals(entity.getUniqueId())).findFirst().orElse(null);
        if (u == null || !g.alive(p) || g.killer(p) || g.data(p).stunUntil > g.tick || g.data(p).lockUntil > g.tick || g.data(p).cloakUntil > g.tick) return;
        if (u.kind != Kind.COMPUTER && u.kind != Kind.WALL && u.kind != Kind.MUSIC && u.kind != Kind.BOT && u.kind != Kind.PUPPET) return;
        if (!cooldowns.use(p.getUniqueId(), "utility_hit", g.tick, 8)) return;
        if (--u.health <= 0) { remove(u); if (u.kind == Kind.COMPUTER) g.award(p, "computer-destroyed"); }
        else particles(entity.getLocation().add(0, 1, 0), Particle.CRIT, 4);
    }
    private void updateUtility(Utility u) {
        if (!utilities.contains(u)) return;
        Player owner = Bukkit.getPlayer(u.owner);
        if (!u.entity.isValid() || u.expires <= g.tick || owner == null || !g.alive(owner)) { remove(u); return; }
        Location at = u.entity.getLocation();
        switch (u.kind) {
            case BANANA -> {
                var candidates = new ArrayList<>(g.enemies(owner)); candidates.add(owner);
                Player target = near(at, candidates, 1).stream().findFirst().orElse(null);
                if (target != null) {
                    if (stun(target, 40) && !target.equals(owner)) g.award(owner, "successful-stun");
                    if (g.alive(target)) target.setVelocity(new Vector(0, .6, 0)); remove(u);
                }
            }
            case PAD, CARE_PAD -> {
                for (Player target : near(at, allies(owner), 1.5)) {
                    if (u.touched.getOrDefault(target.getUniqueId(), 0L) > g.tick) continue;
                    u.touched.put(target.getUniqueId(), g.tick + (u.kind == Kind.CARE_PAD ? 20 : 60));
                    boolean helped = u.kind == Kind.PAD;
                    if (u.kind == Kind.PAD) effect(target, PotionEffectType.SPEED, 60, 1); else helped = heal(target, .4) > 0;
                    if (helped && !target.equals(owner) && u.touched.putIfAbsent(awardKey(target), Long.MAX_VALUE) == null)
                        g.award(owner, "successful-support");
                }
            }
            case MUSIC -> {
                Player target = near(at, g.enemies(owner), 7).stream().min(Comparator.comparingDouble(p -> distance(at, p.getLocation()))).orElse(null);
                if (target != null) { effect(target, PotionEffectType.SLOWNESS, 10, 1); if (g.tick % 20 == 0) reveal(owner, target, 10); }
                if (g.tick % 40 == 0) g.media.at(at, "ability.copywrite", Sound.BLOCK_NOTE_BLOCK_HARP, .5f, .7f);
            }
            case BOT -> {
                if (u.nextTrigger <= g.tick && !near(at, g.enemies(owner), 5).isEmpty()) {
                    u.nextTrigger = g.tick + 15; u.beeps++;
                    g.media.at(at, "event.bot_beep", Sound.BLOCK_NOTE_BLOCK_PLING, 1, .6f + u.beeps * .2f);
                    if (u.beeps >= 5) { remove(u); explosion(owner, at, 4, 5); }
                }
            }
            case PUPPET -> {
                Player target = nearest(owner, near(at, g.enemies(owner), 12), Double.MAX_VALUE);
                if (target != null) {
                    Vector step = horizontal(target.getLocation().toVector().subtract(at.toVector())).multiply(.35);
                    Location next = at.clone().add(step);
                    if (Game.safe(next)) u.entity.teleport(next);
                    if (distance(at, target.getLocation()) < 1.4) { remove(u); damage(owner, target, 4); }
                }
            }
            case WALL -> { if (g.tick % 20 == 0) particles(at.clone().add(0, 1, 0), Particle.ENCHANT, 5); }
            case COMPUTER -> { if (g.tick % 20 == 0) particles(at.clone().add(0, 1, 0), Particle.ELECTRIC_SPARK, 3); }
        }
    }
    private UUID awardKey(Player p) { return new UUID(p.getUniqueId().getMostSignificantBits() ^ Long.MIN_VALUE, p.getUniqueId().getLeastSignificantBits()); }
    private void repurpose(Player p) {
        var s = g.data(p);
        if (s.pocket != null) {
            Ability pocket = s.pocket; s.pocket = null;
            switch (pocket) {
                case IMPLEMENT -> shoot(p, 1.2, .8, Particle.CRIT, at -> explosion(p, at, 2, 5));
                case COPYWRITE -> { effect(p, PotionEffectType.SPEED, 100, 2); for (Player target : g.enemies(p)) reveal(p, target, 80); }
                default -> place(p, Kind.PUPPET, ground(p, 2), 300, 2, Material.PLAYER_HEAD);
            }
            return;
        }
        Utility u = utilities.stream().filter(it -> it.owner.equals(p.getUniqueId()) && (it.kind == Kind.WALL || it.kind == Kind.MUSIC))
                .filter(it -> distance(p.getLocation(), it.entity.getLocation()) < 4)
                .min(Comparator.comparingDouble(it -> distance(p.getLocation(), it.entity.getLocation()))).orElse(null);
        if (u != null) { s.pocket = u.kind == Kind.WALL ? IMPLEMENT : COPYWRITE; remove(u); }
        else {
            Player target = aimed(p, 3.5, .6);
            if (target != null && damage(p, target, 3)) s.pocket = REPURPOSE;
        }
        Game.tell(p, s.pocket == null ? "Nothing in reach to pocket." : "Pocketed! Use Repurpose again to release.");
    }
    private void shoot(Player p, double speed, double radius, Particle particle, Consumer<Location> impact) {
        Vector direction = p.getEyeLocation().getDirection();
        if (g.killer(p) && g.data(p).killer == Killer.KILLDROID && g.data(p).flightUntil > g.tick) {
            Player target = nearest(p, g.enemies(p), 40);
            if (target != null && p.hasLineOfSight(target)) direction = target.getEyeLocation().toVector().subtract(p.getEyeLocation().toVector()).normalize();
        }
        shots.add(new Shot(p, g.data(p), p.getEyeLocation(), direction.multiply(speed), radius, particle, impact));
        g.media.at(p.getLocation(), "ability.eject", Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1, .7f);
    }
    private void updateShots() {
        for (Shot shot : List.copyOf(shots)) {
            if (!shots.contains(shot)) continue;
            if (!g.alive(shot.owner) || g.data(shot.owner) != shot.session || --shot.life < 0 || !shot.location.getWorld().isChunkLoaded(shot.location.getBlockX() >> 4, shot.location.getBlockZ() >> 4)) { shots.remove(shot); continue; }
            var hit = shot.location.getWorld().rayTrace(shot.location, shot.velocity.clone().normalize(), shot.velocity.length(),
                    FluidCollisionMode.NEVER, true, shot.radius, entity -> entity instanceof Player p && g.alive(p) && g.killer(p) != g.killer(shot.owner));
            Location end = hit == null ? shot.location.clone().add(shot.velocity) : hit.getHitPosition().toLocation(shot.location.getWorld());
            particles(end, shot.particle, 2);
            if (hit != null) { shots.remove(shot); shot.impact.accept(end); }
            else shot.location = end;
        }
    }
    private void explosion(Player owner, Location at, double radius, double amount) {
        particles(at, Particle.EXPLOSION, 1); g.media.at(at, "event.explosion", Sound.ENTITY_GENERIC_EXPLODE, 1, 1);
        for (Player victim : near(at, g.enemies(owner), radius)) {
            var line = at.getWorld().rayTraceBlocks(at.clone().add(0, .1, 0), victim.getEyeLocation().toVector().subtract(at.toVector()).normalize(),
                    Math.max(.01, at.distance(victim.getEyeLocation()) - .3), FluidCollisionMode.NEVER, true);
            if (line == null) damage(owner, victim, amount);
        }
    }
    private Player aimed(Player p, double distance, double radius) {
        return aimed(p, p.getEyeLocation(), p.getEyeLocation().getDirection(), distance, radius);
    }
    private Player aimed(Player p, Location start, Vector direction, double distance, double radius) {
        var hit = p.getWorld().rayTrace(start, direction, distance,
                FluidCollisionMode.NEVER, true, radius, e -> e instanceof Player target && g.alive(target) && g.killer(target) != g.killer(p));
        return hit != null && hit.getHitEntity() instanceof Player target ? target : null;
    }
    private Location ground(Player p, double range) {
        var hit = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getEyeLocation().getDirection(), range, FluidCollisionMode.NEVER, true);
        Location target = hit == null ? p.getLocation().add(horizontal(p.getLocation().getDirection()).multiply(Math.min(range, 3)))
                : hit.getHitPosition().toLocation(p.getWorld()).subtract(p.getLocation().getDirection().multiply(.25));
        Location floor = floor(target);
        return floor == null ? p.getLocation() : floor;
    }
    private Location floor(Location target) {
        var hit = target.getWorld().rayTraceBlocks(target.clone().add(0, 1, 0), new Vector(0, -1, 0), 6, FluidCollisionMode.NEVER, true);
        return hit == null ? null : hit.getHitPosition().toLocation(target.getWorld()).add(0, .05, 0);
    }
    private Vector facing(float yaw) {
        double angle = Math.toRadians(yaw);
        return new Vector(-Math.sin(angle), 0, Math.cos(angle));
    }
    private List<Player> allies(Player p) {
        return g.alive(g.killer(p) ? RoundEngine.Role.KILLER : RoundEngine.Role.CIVILIAN);
    }
    private List<Player> near(Location at, List<Player> candidates, double radius) { return candidates.stream().filter(p -> distance(at, p.getLocation()) <= radius).toList(); }
    private Player nearest(Player p, List<Player> candidates, double max) {
        return candidates.stream().filter(target -> distance(p.getLocation(), target.getLocation()) <= max)
                .min(Comparator.comparingDouble(target -> distance(p.getLocation(), target.getLocation()))).orElse(null);
    }
    private boolean inFront(Player p, Player target, double dot) {
        Vector difference = target.getLocation().toVector().subtract(p.getLocation().toVector());
        return difference.lengthSquared() < .01 || difference.normalize().dot(p.getLocation().getDirection()) >= dot;
    }
    private static boolean sameWorld(Location a, Location b) { return Objects.equals(a.getWorld(), b.getWorld()); }
    private static double distance(Location a, Location b) { return sameWorld(a, b) ? a.distance(b) : Double.POSITIVE_INFINITY; }
    private static double horizontalDistance(Location a, Location b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }
    private static Vector horizontal(Vector v) { Vector result = v.clone().setY(0); return result.lengthSquared() < .001 ? new Vector(0, 0, 1) : result.normalize(); }
    private void particles(Location at, Particle particle, int count) { at.getWorld().spawnParticle(particle, at, count, .2, .2, .2, 0); }
    private boolean showdown() {
        return g.lastStand.variant == LastStand.Variant.VIGILANTE;
    }
    private boolean showtime() {
        return g.lastStand.variant == LastStand.Variant.SHOWTIME;
    }
    void lastMan() {
        if (showdown()) for (Player p : g.alive(RoundEngine.Role.CIVILIAN)) {
            g.data(p).loaded = true; cooldowns.clear(p.getUniqueId(), REVOLVER.id());
        }
        if (showtime()) for (Player p : g.alive(RoundEngine.Role.CIVILIAN)) cooldowns.clear(p.getUniqueId(), BANANA.id());
    }
    void clearPlayer(Player p) {
        cooldowns.clear(p.getUniqueId());
        for (Player viewer : Bukkit.getOnlinePlayers()) { viewer.showPlayer(g.plugin, p); p.showPlayer(g.plugin, viewer); }
        for (Utility u : List.copyOf(utilities)) if (u.owner.equals(p.getUniqueId())) remove(u);
        harkenFields.removeIf(field -> field.owner().equals(p));
        shots.removeIf(shot -> shot.owner.equals(p)); delayed.removeIf(task -> task.owner.equals(p.getUniqueId()));
        var s = g.data(p);
        if (s != null) { s.cloakUntil = 0; s.stalkUntil = 0; s.flightUntil = 0; s.tetherUntil = 0; }
    }
    void clear() {
        delayed.clear(); shots.clear(); harkenFields.clear(); cooldowns.clear();
        for (Utility u : List.copyOf(utilities)) remove(u);
        for (UUID id : List.copyOf(g.players.keySet())) { Player p = Bukkit.getPlayer(id); if (p != null) clearPlayer(p); }
    }
}
