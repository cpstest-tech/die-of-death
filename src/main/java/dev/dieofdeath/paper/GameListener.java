package dev.dieofdeath.paper;

import dev.dieofdeath.core.RoundEngine;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import java.util.Objects;

final class GameListener implements Listener {
    private final Game g;
    GameListener(Game game) { g = game; }
    @EventHandler public void join(PlayerJoinEvent e) { g.recover(e.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent e) { g.leave(e.getPlayer()); g.media.disconnect(e.getPlayer()); }
    @EventHandler public void kick(PlayerKickEvent e) { g.leave(e.getPlayer()); g.media.disconnect(e.getPlayer()); }
    @EventHandler public void resourcePack(PlayerResourcePackStatusEvent e) { g.media.status(e); }
    @EventHandler(priority = EventPriority.HIGHEST) public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!g.managed(p)) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || !g.alive(p)) return;
        String item = g.itemId(p, e.getItem()); if (item == null) return;
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean left = e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.LEFT_CLICK_BLOCK;
        if (item.equals("killer")) {
            if (right && p.isSneaking()) g.abilities.cycle(p);
            else if (right) g.abilities.special(p);
            else if (left) g.abilities.primary(p);
        } else if (right) {
            try { g.abilities.use(p, Ability.valueOf(item.toUpperCase(java.util.Locale.ROOT))); }
            catch (IllegalArgumentException ignored) { }
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e) {
        if (!g.managed(e.getPlayer())) return;
        e.setCancelled(true);
        if ("killer".equals(g.itemId(e.getPlayer(), e.getMainHandItem()))
                || "killer".equals(g.itemId(e.getPlayer(), e.getOffHandItem()))) {
            Player p = e.getPlayer();
            if (p.isSneaking() && g.alive(p) && g.data(p).killer == Killer.HARKEN) g.abilities.enrage(p);
            else g.abilities.cycle(p);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void damage(EntityDamageEvent e) {
        if (g.lobbyDisplay.tagged(e.getEntity())) { e.setCancelled(true); return; }
        if (g.abilities.utility(e.getEntity())) {
            e.setCancelled(true);
            if (e instanceof EntityDamageByEntityEvent by && by.getDamager() instanceof Player p) g.abilities.hitUtility(p, e.getEntity());
            return;
        }
        Player source = null;
        if (e instanceof EntityDamageByEntityEvent by) {
            if (by.getDamager() instanceof Player p) source = p;
            else if (by.getDamager() instanceof Projectile shot && shot.getShooter() instanceof Player p) source = p;
        }
        if (!(e.getEntity() instanceof Player victim)) {
            if (source != null && g.managed(source)) e.setCancelled(true);
            return;
        }
        if (!g.managed(victim) && (source == null || !g.managed(source))) return;
        e.setCancelled(true);
        if (e instanceof EntityDamageByEntityEvent) {
            if (source != null && "killer".equals(g.itemId(source, source.getInventory().getItemInMainHand()))) g.abilities.primary(source);
            return;
        }
        if (g.alive(victim)) {
            var state = g.data(victim);
            if (e.getCause() == EntityDamageEvent.DamageCause.FALL && (state.flightUntil > g.tick || state.killer == Killer.KILLDROID && g.killer(victim))) return;
            if (e.getCause() == EntityDamageEvent.DamageCause.VOID) {
                if (g.killer(victim) && state.killer == Killer.KILLDROID) {
                    g.abilities.environmentalDamage(victim, 20);
                    if (g.alive(victim)) victim.teleport(g.killerSpawn());
                } else g.eliminate(victim);
            } else g.abilities.environmentalDamage(victim, e.getFinalDamage());
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void move(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!g.inRound(p) || e.getTo() == null) return;
        Location from = e.getFrom(), to = e.getTo();
        boolean moving = !Objects.equals(from.getWorld(), to.getWorld()) || from.distanceSquared(to) > .000001;
        if (!moving) return;
        if (g.engine.view().state() == RoundEngine.State.DRAFT || g.abilities.blocksMovement(p, to)) {
            Location stop = from.clone(); stop.setYaw(to.getYaw()); stop.setPitch(to.getPitch()); e.setTo(stop);
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void teleport(PlayerTeleportEvent e) {
        if (g.inRound(e.getPlayer()) && e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN) e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void inventory(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof Menus.Holder menu) {
            e.setCancelled(true);
            if (e.getRawSlot() >= 0 && e.getRawSlot() < e.getView().getTopInventory().getSize()) {
                // Close/open on the next tick to respect InventoryClickEvent's transaction boundary.
                int slot = e.getRawSlot();
                g.plugin.getServer().getScheduler().runTask(g.plugin, () -> {
                    if (!p.isOnline()) return;
                    try { g.menus.click(p, menu, slot); }
                    catch (IllegalArgumentException | IllegalStateException ex) { Game.tell(p, ex.getMessage()); }
                });
            }
        } else if (g.managed(p)) e.setCancelled(true);
    }
    @EventHandler public void drag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && (g.managed(p) || e.getView().getTopInventory().getHolder() instanceof Menus.Holder)) e.setCancelled(true);
    }
    @EventHandler public void drop(PlayerDropItemEvent e) { if (g.managed(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void pickup(EntityPickupItemEvent e) { if (e.getEntity() instanceof Player p && g.managed(p)) e.setCancelled(true); }
    @EventHandler public void xp(PlayerExpChangeEvent e) { if (g.managed(e.getPlayer())) e.setAmount(0); }
    @EventHandler public void food(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && g.managed(p)) e.setCancelled(true); }
    @EventHandler public void regain(EntityRegainHealthEvent e) { if (e.getEntity() instanceof Player p && g.managed(p)) e.setCancelled(true); }
    @EventHandler public void consume(PlayerItemConsumeEvent e) { if (g.managed(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void breakBlock(BlockBreakEvent e) { if (g.managed(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void placeBlock(BlockPlaceEvent e) { if (g.managed(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void entityInteract(PlayerInteractEntityEvent e) {
        if (g.lobbyDisplay.tagged(e.getRightClicked())) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) g.lobbyDisplay.interact(e.getPlayer(), e.getRightClicked());
            return;
        }
        if (g.managed(e.getPlayer()) || g.abilities.utility(e.getRightClicked())) e.setCancelled(true);
    }
    @EventHandler public void armorStand(PlayerArmorStandManipulateEvent e) {
        if (g.managed(e.getPlayer()) || g.abilities.utility(e.getRightClicked())) e.setCancelled(true);
    }
    @EventHandler public void death(PlayerDeathEvent e) {
        if (!g.managed(e.getEntity())) return;
        e.getDrops().clear(); e.setDroppedExp(0); e.setKeepInventory(true); e.setKeepLevel(true);
        g.eliminate(e.getEntity());
    }
    @EventHandler public void respawn(PlayerRespawnEvent e) {
        if (g.managed(e.getPlayer()) && g.lobby() != null) e.setRespawnLocation(g.lobby());
        g.plugin.getServer().getScheduler().runTask(g.plugin, () -> {
            Player p = e.getPlayer();
            if (!g.managed(p)) { g.recover(p); return; }
            var state = g.engine.view().state();
            if (state == RoundEngine.State.ACTIVE || state == RoundEngine.State.DRAFT) p.setGameMode(GameMode.SPECTATOR);
            else {
                try { g.recovery.restore(p, false); p.teleport(g.lobby()); p.setInvulnerable(true); }
                catch (java.io.IOException ex) { g.plugin.getLogger().warning("Respawn restoration failed: " + ex.getMessage()); }
            }
        });
    }
    @EventHandler public void chunkLoad(ChunkLoadEvent e) {
        // Utilities are not persistent. Clean up remnants from an older interrupted process, if any.
        for (Entity entity : e.getChunk().getEntities()) if ((g.abilities.utility(entity) && !g.abilities.knownUtility(entity))
                || (g.lobbyDisplay.tagged(entity) && !g.lobbyDisplay.known(entity))) entity.remove();
    }
}
