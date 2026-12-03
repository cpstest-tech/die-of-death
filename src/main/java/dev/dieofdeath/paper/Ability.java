package dev.dieofdeath.paper;

import org.bukkit.Material;

public enum Ability {
    ADRENALINE("Adrenaline", Material.SUGAR, 35, "Run faster for 6s, then recover; abilities locked during the burst."),
    BANANA("Banana Peel", Material.YELLOW_DYE, 20, "After a windup, toss a peel; the killer and its owner can slip."),
    BLOCK("Block", Material.SHIELD, 40, "Brace for 2s; block one hit and heal on success."),
    BONUS_PAD("BonusPad", Material.LIGHT_WEIGHTED_PRESSURE_PLATE, 60, "Build a temporary speed pad. Caretaker turns it into CarePad."),
    CARETAKER("Caretaker", Material.GLISTERING_MELON_SLICE, 30, "Heal nearby teammates in front of you; reduces maximum health."),
    CLOAK("Cloak", Material.PHANTOM_MEMBRANE, 40, "Fade out for 5s; taking damage reveals you. Abilities locked."),
    DASH("Dash", Material.FEATHER, 20, "Dash forward, consuming up to 35 stamina."),
    HOTDOG("Hotdog", Material.COOKED_BEEF, 25, "Eat for 3s to heal; gain maximum health and lose maximum stamina."),
    PUNCH("Punch", Material.BRICK, 40, "Wind up a short punch that damages and stuns the killer."),
    REVOLVER("Revolver", Material.IRON_HORSE_ARMOR, 15, "Fire a stunning shot; use again to reload. Costs maximum stamina."),
    TAUNT("Taunt", Material.GOAT_HORN, 25, "Taunt a nearby killer; gain brief protection and reveal them."),
    SWING("Swing", Material.IRON_SWORD, 1, "Basic melee attack."),
    CLEAVE("Cleave", Material.IRON_AXE, 25, "Lunge, strike, and inflict bleeding."),
    HOWL("Howl", Material.ECHO_SHARD, 35, "Wind up a howl that slows civilians in range."),
    STALK("Stalk", Material.ENDER_EYE, 15, "Become invisible and fast; attacks are locked. Recast to end early."),
    FIREWALL_BYPASS("Firewall Bypass", Material.OBSERVER, 15, "Place a destructible computer that strengthens Bolt nearby."),
    BOLT("Bolt", Material.LIGHTNING_ROD, 20, "Charge forward; computers increase damage. Both players stagger."),
    RIFT("Rift", Material.ENDER_PEARL, 25, "Consume your computer nearest a civilian to teleport and inflict bleed."),
    IMPLEMENT("Implement", Material.BRICKS, 15, "Create a temporary wall of destructible magical barriers."),
    COPYWRITE("Copywrite", Material.JUKEBOX, 35, "Place a music box that slows and reveals the nearest civilian."),
    REPURPOSE("Repurpose", Material.BUNDLE, 5, "Pocket your wall, music box, or a civilian imprint; use again to release."),
    EJECT("Eject", Material.FIRE_CHARGE, 2.5, "Launch a rocket; Flight adds aim assistance."),
    FLIGHT("Flight", Material.FIREWORK_ROCKET, 20, "Lift off, move forward, and descend; stun or collision ends flight."),
    DEPLOY("Deploy", Material.DISPENSER, 15, "Deploy a killbot; proximity triggers warning beeps and an explosion."),
    DETONATE("Detonate", Material.TNT, 35, "Charge up, rush forward, then explode with self damage."),
    REPRESS("Repress", Material.ENDER_EYE, 25, "Create a Noise zone that marks nearby civilians and restores health."),
    TANGLE("Tangle", Material.TRIDENT, 25, "Throw a spear tether to pull a civilian."),
    IMMOLATE("Immolate", Material.BLAZE_ROD, 35, "Sacrifice health for Noise, speed, and a civilian reveal."),
    STAB("Stab", Material.IRON_SWORD, 1, "Stab and mark a civilian as Noisy."),
    AGITATION("Agitation", Material.TRIDENT, 25, "Leave a trail of shockwaves that mark civilians as Noisy."),
    PUMMEL("Pummel", Material.TRIDENT, 35, "Grab a civilian at close range. A missed grab throws Tangle."),
    LIGHT_PIERCER("Light Piercer", Material.TRIDENT, 25, "Leave a longer, wider trail of shockwaves while Enraged.");

    public final String label, description;
    public final Material item;
    public final double cooldown;
    Ability(String label, Material item, double cooldown, String description) {
        this.label = label; this.item = item; this.cooldown = cooldown; this.description = description;
    }
    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    public static java.util.List<Ability> civilianPool() {
        return java.util.Arrays.stream(values()).filter(a -> a.ordinal() <= TAUNT.ordinal()).toList();
    }
}
