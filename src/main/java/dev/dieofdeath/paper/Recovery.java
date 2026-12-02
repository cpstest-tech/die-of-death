package dev.dieofdeath.paper;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import java.io.*;
import java.util.*;

/** Save original player state before changing it, and keep it through rounds until the player leaves. */
final class Recovery {
    private final File folder;
    Recovery(File dataFolder) { folder = new File(dataFolder, "recovery"); }
    private File file(UUID id) { return new File(folder, id + ".yml"); }
    boolean exists(UUID id) { return file(id).isFile(); }
    void capture(Player p) throws IOException {
        if (exists(p.getUniqueId())) throw new IOException("Unrestored player state exists for " + p.getName());
        var y = new YamlConfiguration();
        y.set("location", p.getLocation()); y.set("inventory", Arrays.asList(p.getInventory().getContents()));
        y.set("health", p.getHealth()); y.set("max-health", Objects.requireNonNull(p.getAttribute(Attribute.MAX_HEALTH)).getBaseValue());
        y.set("food", p.getFoodLevel()); y.set("saturation", p.getSaturation()); y.set("exhaustion", p.getExhaustion());
        y.set("exp", p.getExp()); y.set("level", p.getLevel()); y.set("total-exp", p.getTotalExperience());
        y.set("mode", p.getGameMode().name()); y.set("walk", p.getWalkSpeed()); y.set("fly-speed", p.getFlySpeed());
        y.set("allow-flight", p.getAllowFlight()); y.set("flying", p.isFlying());
        y.set("invulnerable", p.isInvulnerable()); y.set("collidable", p.isCollidable());
        y.set("effects", new ArrayList<>(p.getActivePotionEffects())); y.set("slot", p.getInventory().getHeldItemSlot());
        y.set("fire", p.getFireTicks()); y.set("fall", p.getFallDistance());
        FilesStore.atomicSave(y, file(p.getUniqueId()));
    }
    void restore(Player p, boolean consume) throws IOException {
        File f = file(p.getUniqueId());
        if (!f.isFile()) return;
        if (p.isDead()) return; // Respawn handler retries; preserve the on-disk recovery file.
        var y = YamlConfiguration.loadConfiguration(f);
        var loc = y.getLocation("location");
        if (loc == null || loc.getWorld() == null) throw new IOException("Original world is not loaded for " + p.getName());
        p.closeInventory();
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        p.setGameMode(GameMode.valueOf(y.getString("mode", "SURVIVAL")));
        p.setAllowFlight(y.getBoolean("allow-flight")); p.setFlying(y.getBoolean("flying"));
        p.setFlySpeed((float)y.getDouble("fly-speed", .1)); p.setWalkSpeed((float)y.getDouble("walk", .2));
        p.setInvulnerable(y.getBoolean("invulnerable")); p.setCollidable(y.getBoolean("collidable", true));
        Objects.requireNonNull(p.getAttribute(Attribute.MAX_HEALTH)).setBaseValue(y.getDouble("max-health", 20));
        p.setHealth(Math.max(.1, Math.min(y.getDouble("health", 20), p.getMaxHealth())));
        var contents = y.getList("inventory", List.of());
        p.getInventory().setContents(contents.toArray(new ItemStack[0]));
        p.getInventory().setHeldItemSlot(y.getInt("slot"));
        for (Object effect : y.getList("effects", List.of())) if (effect instanceof PotionEffect e) p.addPotionEffect(e);
        p.setFoodLevel(y.getInt("food", 20)); p.setSaturation((float)y.getDouble("saturation", 5));
        p.setExhaustion((float)y.getDouble("exhaustion"));
        p.setTotalExperience(y.getInt("total-exp")); p.setLevel(y.getInt("level")); p.setExp((float)y.getDouble("exp"));
        p.setFireTicks(y.getInt("fire")); p.setFallDistance((float)y.getDouble("fall"));
        if (!p.teleport(loc)) throw new IOException("Original location teleport was cancelled for " + p.getName());
        if (consume) java.nio.file.Files.delete(f.toPath());
    }
}
