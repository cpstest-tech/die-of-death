package dev.dieofdeath.paper;

import dev.dieofdeath.core.RoundEngine;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Namespaced assets, additive pack delivery, vanilla fallbacks and per-player music. */
final class Media {
    static final UUID PACK_ID = UUID.nameUUIDFromBytes("dieofdeath:resource-pack".getBytes(StandardCharsets.UTF_8));
    private final Game g;
    private final Properties bundled = new Properties();
    private final Set<UUID> offered = new HashSet<>(), loaded = new HashSet<>();
    private final Map<UUID, String> tracks = new HashMap<>();
    private final Map<UUID, Long> nextMusic = new HashMap<>();

    Media(Game game) {
        g = game;
        try (InputStream input = g.plugin.getResource("resource-pack.properties")) {
            if (input != null) bundled.load(input);
        } catch (IOException e) { throw new IllegalStateException("Cannot read bundled resource pack metadata", e); }
    }
    static ItemStack model(ItemStack item, String id) {
        item.setItemMeta(appearance(item.getItemMeta(), id));
        return item;
    }
    static ItemMeta appearance(ItemMeta meta, String id) {
        var data = meta.getCustomModelDataComponent(); data.setStrings(List.of("dieofdeath:" + id));
        meta.setCustomModelDataComponent(data);
        meta.getPersistentDataContainer().set(new NamespacedKey("dieofdeath", "appearance"), PersistentDataType.STRING, "dieofdeath:" + id);
        return meta;
    }
    static String modelId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return "";
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(new NamespacedKey("dieofdeath", "appearance"), PersistentDataType.STRING, "");
    }
    String url() {
        String override = g.plugin.getConfig().getString("resource-pack.url", "");
        return override.isBlank() ? bundled.getProperty("url", "") : override;
    }
    String sha1() {
        String override = g.plugin.getConfig().getString("resource-pack.url", "");
        return override.isBlank() ? bundled.getProperty("sha1", "") : g.plugin.getConfig().getString("resource-pack.sha1", "");
    }
    ResourcePackInfo packInfo() {
        URI uri = URI.create(url());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || !sha1().matches("[0-9a-fA-F]{40}"))
            throw new IllegalArgumentException("Resource pack needs an HTTPS URL and a 40-character SHA-1.");
        return ResourcePackInfo.resourcePackInfo(PACK_ID, uri, sha1());
    }
    boolean loaded(Player p) { return loaded.contains(p.getUniqueId()) || g.plugin.getConfig().getBoolean("resource-pack.assume-installed", false); }
    void offer(Player p, boolean explicit) {
        if (!explicit && (!g.plugin.getConfig().getBoolean("resource-pack.auto-send", true) || offered.contains(p.getUniqueId()))) return;
        try {
            ResourcePackRequest request = ResourcePackRequest.resourcePackRequest().packs(packInfo()).replace(false)
                    .required(g.plugin.getConfig().getBoolean("resource-pack.required", false))
                    .prompt(Component.text("Die of Death: oggetti, maschere, effetti sonori e musiche del minigioco.")).build();
            p.sendResourcePacks(request); offered.add(p.getUniqueId());
            Game.tell(p, "Resource pack requested. Accept the download for custom graphics and audio.");
        } catch (IllegalArgumentException ex) {
            g.plugin.getLogger().warning("Resource pack configuration: " + ex.getMessage());
            Game.tell(p, "Resource pack unavailable; vanilla graphics and sounds remain enabled.");
        }
    }
    void status(PlayerResourcePackStatusEvent event) {
        if (!PACK_ID.equals(event.getID())) return;
        Player p = event.getPlayer();
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            loaded.add(p.getUniqueId()); nextMusic.remove(p.getUniqueId());
            if (g.alive(p) && g.killer(p)) dress(p);
            if (g.managed(p)) Game.tell(p, "Die of Death resource pack loaded.");
        } else if (Set.of("DECLINED", "FAILED_DOWNLOAD", "INVALID_URL", "FAILED_RELOAD", "DISCARDED").contains(event.getStatus().name())) {
            loaded.remove(p.getUniqueId()); stopMusic(p);
            if (g.alive(p) && g.killer(p)) dress(p);
            if (g.managed(p)) Game.tell(p, "Using vanilla graphics and sounds. /dod pack retries the resource pack.");
        }
    }
    void at(Location at, String event, Sound fallback, float volume, float pitch) {
        if (at.getWorld() == null) return;
        for (Player p : at.getWorld().getPlayers()) {
            if (!g.managed(p) || p.getLocation().distanceSquared(at) > Math.max(256, volume * volume * 256)) continue;
            if (loaded(p) && g.plugin.getConfig().getBoolean("resource-pack.custom-sounds", true))
                p.playSound(at, "dieofdeath:" + event, SoundCategory.PLAYERS, volume, pitch);
            else p.playSound(at, fallback, SoundCategory.PLAYERS, volume, pitch);
        }
    }
    void cue(Player p, String event, Sound fallback) {
        if (loaded(p) && g.plugin.getConfig().getBoolean("resource-pack.custom-sounds", true))
            p.playSound(p.getLocation(), "dieofdeath:" + event, SoundCategory.PLAYERS, .7f, 1);
        else p.playSound(p.getLocation(), fallback, SoundCategory.PLAYERS, .7f, 1);
    }
    void broadcast(String event, Sound fallback) {
        for (UUID id : g.engine.queued()) { Player p = Bukkit.getPlayer(id); if (p != null) cue(p, event, fallback); }
    }
    void dress(Player p) {
        if (!g.plugin.getConfig().getBoolean("resource-pack.killer-outfits", true) || !g.killer(p)) return;
        Killer killer = g.data(p).killer;
        ItemStack head = model(new ItemStack(Material.CARVED_PUMPKIN), "head/" + killer.name().toLowerCase(Locale.ROOT));
        String reference = switch (killer) {
            case PURSUER -> "MeQuot"; case BADWARE -> "Cookieware"; case ARTFUL -> "Devesto";
            case KILLDROID -> "JetDroid"; case HARKEN -> "Mr. Screwy";
        };
        var meta = head.getItemMeta(); meta.displayName(Component.text(killer.label + " • " + reference));
        meta.lore(List.of(Component.text("Riferimento visivo: " + reference)));
        var equippable = meta.getEquippable(); equippable.setSlot(EquipmentSlot.HEAD); equippable.setCameraOverlay(null);
        meta.setEquippable(equippable); head.setItemMeta(meta); p.getInventory().setHelmet(head);
        Color color = switch (killer) {
            case PURSUER -> Color.fromRGB(0x4c2b64); case BADWARE -> Color.fromRGB(0x94582f);
            case ARTFUL -> Color.fromRGB(0x6a3915); case KILLDROID -> Color.fromRGB(0x395378); case HARKEN -> Color.fromRGB(0x707c87);
        };
        for (Material material : List.of(Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS)) {
            ItemStack armor = new ItemStack(material); var armorMeta = (LeatherArmorMeta)armor.getItemMeta();
            armorMeta.displayName(Component.text(reference + " • " + material.name().split("_")[1]));
            armorMeta.setColor(color); armorMeta.setUnbreakable(true);
            if (loaded(p)) {
                var equipment = armorMeta.getEquippable();
                equipment.setModel(new NamespacedKey("dieofdeath", killer.name().toLowerCase(Locale.ROOT)));
                armorMeta.setEquippable(equipment);
            }
            armor.setItemMeta(armorMeta);
            switch (material) {
                case LEATHER_CHESTPLATE -> p.getInventory().setChestplate(armor);
                case LEATHER_LEGGINGS -> p.getInventory().setLeggings(armor);
                case LEATHER_BOOTS -> p.getInventory().setBoots(armor);
                default -> { }
            }
        }
    }
    void tick() {
        if (g.tick % 20 != 0) return;
        for (UUID id : g.engine.queued()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            if (!loaded(p) || !g.plugin.getConfig().getBoolean("resource-pack.music", true)) { stopMusic(p); continue; }
            String wanted = desiredTrack(p);
            if (!wanted.equals(tracks.get(id))) { stopMusic(p); tracks.put(id, wanted); }
            if (nextMusic.getOrDefault(id, 0L) <= g.tick) {
                p.playSound(p, wanted, SoundCategory.MUSIC,
                        (float)Math.max(0, Math.min(1, g.plugin.getConfig().getDouble("resource-pack.music-volume", .35))), 1);
                int seconds = wanted.equals(lmsMusic()) && g.engine.view().lastMan()
                        ? g.plugin.getConfig().getInt("resource-pack.lms-music." + g.lastStand.variant.id + ".seconds", 12) : 12;
                nextMusic.put(id, g.tick + 20L * Math.max(1, seconds));
            }
        }
    }
    private String desiredTrack(Player p) {
        var view = g.engine.view();
        if (view.state() == RoundEngine.State.DRAFT) return "dieofdeath:music.draft";
        if (view.state() != RoundEngine.State.ACTIVE) return "dieofdeath:music.lobby";
        if (view.lastMan()) return lmsMusic();
        if (!g.alive(p)) return "dieofdeath:music.ambient";
        for (Player target : g.enemies(p)) {
            Player killer = g.killer(p) ? p : target;
            if (target.getWorld().equals(p.getWorld()) && p.getLocation().distanceSquared(target.getLocation()) < 324
                    && g.data(killer).stalkUntil <= g.tick && g.data(target).cloakUntil <= g.tick)
                return "dieofdeath:music." + g.data(killer).killer.name().toLowerCase(Locale.ROOT);
        }
        return "dieofdeath:music.ambient";
    }
    private String lmsMusic() {
        String key = g.plugin.getConfig().getString("resource-pack.lms-music." + g.lastStand.variant.id + ".sound", "");
        return key != null && key.matches("[a-z0-9._-]+:[a-z0-9/._-]+") ? key : "dieofdeath:music.last_man";
    }
    private void stopMusic(Player p) {
        String previous = tracks.remove(p.getUniqueId()); nextMusic.remove(p.getUniqueId());
        if (previous != null) p.stopSound(previous, SoundCategory.MUSIC);
    }
    void leave(Player p) { stopMusic(p); }
    void disconnect(Player p) { stopMusic(p); offered.remove(p.getUniqueId()); loaded.remove(p.getUniqueId()); }
    void shutdown() { for (Player p : Bukkit.getOnlinePlayers()) stopMusic(p); }
}
