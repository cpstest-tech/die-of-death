package dev.dieofdeath.paper;

import dev.dieofdeath.core.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.*;
import org.bukkit.entity.*;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import java.io.IOException;
import java.util.*;
import java.util.logging.Level;

final class Game {
    final DieOfDeathPlugin plugin;
    final Evilness evilness = new Evilness();
    final FilesStore store;
    final Recovery recovery;
    final RoundEngine engine;
    final Map<UUID, PlayerState> players = new LinkedHashMap<>();
    final Random random = new Random();
    final NamespacedKey itemKey, ownerKey;
    final Abilities abilities;
    final Media media;
    final Menus menus;
    final LastStand lastStand;
    final Lobby lobbyDisplay;
    private final BossBar bar;
    private boolean handling;
    boolean running;
    long tick;

    Game(DieOfDeathPlugin plugin) {
        this.plugin = plugin;
        store = new FilesStore(plugin.getDataFolder()); recovery = new Recovery(plugin.getDataFolder());
        store.load(evilness);
        FileConfiguration c = plugin.getConfig();
        var settings = new RoundEngine.Settings(c.getInt("round.minimum-players"), c.getInt("round.maximum-players"),
                Math.max(30, c.getInt("round.intermission-seconds")), c.getInt("round.draft-seconds"), c.getInt("round.duration-seconds"),
                c.getInt("round.ending-seconds"), c.getInt("round.kill-bonus-seconds"), c.getInt("round.last-man-standing-seconds"));
        engine = new RoundEngine(settings, evilness, random);
        running = c.getBoolean("round.auto-start");
        engine.enabled(false); // Arena setup must be validated before the first countdown.
        itemKey = new NamespacedKey(plugin, "ability"); ownerKey = new NamespacedKey(plugin, "owner");
        media = new Media(this); abilities = new Abilities(this); menus = new Menus(this); lastStand = new LastStand(this); lobbyDisplay = new Lobby(this);
        bar = Bukkit.createBossBar("Die of Death", BarColor.RED, BarStyle.SOLID);
    }
    void startScheduler() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            try { step(); }
            catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Round failed; stopping and restoring players", e);
                engine.stop(); handleEvents();
            }
        }, 1, 1);
    }
    private void step() {
        tick++;
        if (tick % 20 == 0) {
            if (engine.view().state() == RoundEngine.State.WAITING)
                engine.enabled(running && arenaReady());
            engine.tick(); handleEvents();
            var v = engine.view();
            if (v.state() == RoundEngine.State.ACTIVE && v.elapsed() > 0 && v.elapsed() % 60 == 0) {
                for (Player p : alive(RoundEngine.Role.CIVILIAN)) award(p, "survival-per-minute");
            }
            updateBar();
            lobbyDisplay.update();
        }
        abilities.tick();
        lastStand.tick();
        media.tick();
        if (tick % 5 == 0) hud();
        if (tick % 200 == 0) save();
    }
    PlayerState data(Player p) { return players.get(p.getUniqueId()); }
    boolean managed(Player p) { return engine.queued().contains(p.getUniqueId()); }
    boolean inRound(Player p) {
        var v = engine.view();
        return (v.state() == RoundEngine.State.DRAFT || v.state() == RoundEngine.State.ACTIVE) && v.roles().containsKey(p.getUniqueId());
    }
    boolean alive(Player p) {
        return p.isOnline() && !p.isDead() && engine.view().state() == RoundEngine.State.ACTIVE
                && engine.view().alive().contains(p.getUniqueId());
    }
    boolean killer(Player p) { return engine.view().roles().get(p.getUniqueId()) == RoundEngine.Role.KILLER; }
    List<Player> alive(RoundEngine.Role role) {
        var v = engine.view();
        return v.alive().stream().filter(id -> v.roles().get(id) == role).map(Bukkit::getPlayer)
                .filter(Objects::nonNull).filter(Player::isOnline).filter(p -> !p.isDead()).toList();
    }
    List<Player> enemies(Player p) { return alive(killer(p) ? RoundEngine.Role.CIVILIAN : RoundEngine.Role.KILLER); }
    boolean join(Player p) {
        if (managed(p)) { tell(p, "You are already queued."); return false; }
        if (!arenaReady()) { tell(p, arenaProblem()); return false; }
        if (p.isDead() || p.isInsideVehicle()) { tell(p, "Respawn and leave your vehicle first."); return false; }
        try { recovery.capture(p); }
        catch (IOException e) { tell(p, "Could not save your original state; entry cancelled."); plugin.getLogger().log(Level.SEVERE, "State save failed", e); return false; }
        engine.join(p.getUniqueId());
        p.closeInventory(); p.teleport(lobby()); p.setInvulnerable(true);
        bar.addPlayer(p); tell(p, "Queued. /dod leave to return. /dod killer to select your killer.");
        media.offer(p, false);
        return true;
    }
    void leave(Player p) {
        if (!managed(p)) return;
        engine.leave(p.getUniqueId()); handleEvents();
        lastStand.remove(p.getUniqueId());
        abilities.clearPlayer(p); players.remove(p.getUniqueId()); bar.removePlayer(p);
        media.leave(p);
        restore(p, true); tell(p, "You left Die of Death.");
    }
    void recover(Player p) {
        if (recovery.exists(p.getUniqueId()) && !managed(p)) restore(p, true);
    }
    private void restore(Player p, boolean consume) {
        try { recovery.restore(p, consume); }
        catch (IOException | RuntimeException e) {
            tell(p, "State restore could not finish; your backup is kept in plugins/DieOfDeath/recovery.");
            plugin.getLogger().log(Level.SEVERE, "Restore failed for " + p.getUniqueId(), e);
        }
    }
    void eliminate(Player p) { engine.eliminate(p.getUniqueId()); handleEvents(); }
    void handleEvents() {
        if (handling) return;
        handling = true;
        try {
            for (var event : engine.drainEvents()) {
                switch (event) {
                    case RoundEngine.Drafted ignored -> prepareDraft();
                    case RoundEngine.Started ignored -> activate();
                    case RoundEngine.Eliminated e -> {
                        lastStand.remove(e.id());
                        Player p = Bukkit.getPlayer(e.id());
                        if (p != null && !p.isDead()) {
                            media.cue(p, "event.eliminated", Sound.ENTITY_WITHER_HURT);
                            abilities.clearPlayer(p); p.closeInventory(); p.getInventory().clear();
                            p.setGameMode(GameMode.SPECTATOR); tell(p, "Eliminated. You can spectate or /dod leave.");
                        }
                        announce((p == null ? "A player" : p.getName()) + " was eliminated.");
                    }
                    case RoundEngine.LastMan e -> {
                        lastStand.start(e.civilian());
                        announce(lastStand.variant.title + " — " + engine.view().remaining() + " seconds!");
                        abilities.lastMan();
                        media.broadcast("event.last_man", Sound.ENTITY_ENDER_DRAGON_GROWL);
                    }
                    case RoundEngine.Finished e -> finish(e.result());
                }
            }
        } finally { handling = false; }
    }
    private void prepareDraft() {
        if (!arenaReady()) { engine.stop(); return; }
        players.clear();
        List<Location> spawns = civilianSpawns(); int index = 0;
        for (var entry : engine.view().roles().entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p == null) { engine.leave(entry.getKey()); continue; }
            var s = new PlayerState(store.killer(p.getUniqueId())); players.put(p.getUniqueId(), s);
            p.closeInventory(); p.getInventory().clear();
            p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
            p.setGameMode(GameMode.ADVENTURE); p.setAllowFlight(false); p.setInvulnerable(true);
            p.setCollidable(true); p.setFireTicks(0); p.setFallDistance(0);
            p.setFoodLevel(20); p.setSaturation(20); p.setExp(0); p.setLevel(0);
            p.teleport(killer(p) ? killerSpawn() : spawns.get(index++ % spawns.size()));
            if (killer(p)) tell(p, "You are " + s.killer.label + ". Wait for civilians to choose their deck.");
            else {
                var combinations = new ArrayList<List<Ability>>(); var pool = Ability.civilianPool();
                for (int a = 0; a < pool.size(); a++) for (int b = a + 1; b < pool.size(); b++)
                    combinations.add(List.of(pool.get(a), pool.get(b)));
                Collections.shuffle(combinations, random); s.cards = List.copyOf(combinations.subList(0, 3));
                s.loadout = s.cards.getFirst(); menus.draft(p);
                tell(p, "Pick a card, or use /dod choose 1, 2 or 3. Card 1 is the timeout default.");
            }
        }
        announce("Deck of Death: choose your abilities!");
        media.broadcast("event.round_draft", Sound.BLOCK_ENCHANTMENT_TABLE_USE);
    }
    void choose(Player p, int card) {
        var s = data(p);
        if (engine.view().state() != RoundEngine.State.DRAFT || s == null || killer(p) || card < 1 || card > 3)
            throw new IllegalArgumentException("Choose a civilian card during the draft: 1, 2 or 3.");
        s.loadout = s.cards.get(card - 1); p.closeInventory();
        tell(p, "Selected: " + s.loadout.get(0).label + " + " + s.loadout.get(1).label);
    }
    private void activate() {
        for (Player p : alivePlayersIncludingDraft()) {
            var s = data(p); if (s == null) continue;
            p.closeInventory(); p.setInvulnerable(false);
            double health = plugin.getConfig().getDouble(killer(p) ? "combat.killer-health" : "combat.civilian-health");
            if (!killer(p)) {
                if (s.loadout.contains(Ability.CARETAKER)) health -= 5;
                if (s.loadout.contains(Ability.BONUS_PAD)) health -= 2;
                if (s.loadout.contains(Ability.REVOLVER)) s.maxStamina -= 10;
            } else s.maxStamina = s.killer == Killer.ARTFUL ? 90 : 110;
            s.stamina = s.maxStamina;
            Objects.requireNonNull(p.getAttribute(Attribute.MAX_HEALTH)).setBaseValue(Math.max(2, health));
            p.setHealth(p.getMaxHealth()); p.setWalkSpeed(killer(p) ? s.killer.speed : .2f);
            p.getInventory().clear();
            if (killer(p)) {
                p.getInventory().setItem(0, killerItem(p));
                tell(p, "LEFT CLICK: " + s.primary(tick).label + " | RIGHT CLICK: special | SHIFT+RIGHT CLICK or F: cycle special");
            } else for (int i = 0; i < s.loadout.size(); i++) p.getInventory().setItem(i, abilityItem(p, s.loadout.get(i)));
            equipGrants(p);
            p.getInventory().setHeldItemSlot(0);
            media.dress(p);
        }
        save(); announce("The round has begun! Survive until the timer ends.");
        media.broadcast("event.round_start", Sound.ENTITY_WITHER_SPAWN);
    }
    private List<Player> alivePlayersIncludingDraft() {
        return engine.view().alive().stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList();
    }
    private void finish(RoundEngine.Result result) {
        if (result.winner() != RoundEngine.Winner.ABORTED) {
            if (result.winner() == RoundEngine.Winner.CIVILIANS) {
                for (UUID id : result.survivors()) if (result.roles().get(id) == RoundEngine.Role.CIVILIAN)
                    evilness.add(id, plugin.getConfig().getDouble("evilness.round-survived"));
            }
            if (!result.reason().equals("Round timer ended by an administrator")) {
                boolean killerWon = result.winner() == RoundEngine.Winner.KILLERS;
                for (UUID id : result.survivors()) {
                    Player player = Bukkit.getPlayer(id);
                    if (player != null && (result.roles().get(id) == RoundEngine.Role.KILLER) == killerWon)
                        store.win(id, player.getName(), killerWon);
                }
            }
        }
        announce(switch (result.winner()) {
            case KILLERS -> "Killers win! "; case CIVILIANS -> "Civilians win! "; case ABORTED -> "Round cancelled. ";
        } + result.reason());
        media.broadcast("event.round_end", Sound.UI_TOAST_CHALLENGE_COMPLETE);
        lastStand.clear();
        abilities.clear();
        for (UUID id : result.roles().keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && engine.queued().contains(id) && !p.isDead()) {
                restore(p, false); p.teleport(lobby()); p.setInvulnerable(true);
            }
        }
        players.clear(); save();
    }
    void shutdown() {
        engine.stop(); handleEvents(); lastStand.clear(); abilities.clear();
        for (UUID id : engine.queued()) { Player p = Bukkit.getPlayer(id); if (p != null) restore(p, true); }
        lobbyDisplay.clear();
        media.shutdown(); bar.removeAll(); save();
    }
    void save() {
        try { store.save(evilness); }
        catch (IOException e) { plugin.getLogger().log(Level.SEVERE, "Could not save evilness", e); }
    }
    void award(Player p, String reason) { evilness.add(p.getUniqueId(), plugin.getConfig().getDouble("evilness." + reason, 0)); }
    void announce(String message) { for (UUID id : engine.queued()) { Player p = Bukkit.getPlayer(id); if (p != null) tell(p, message); } }
    static void tell(Player p, String message) { p.sendMessage(Component.text("[Die of Death] ", NamedTextColor.RED).append(Component.text(message, NamedTextColor.GRAY))); }
    void grant(Player p, Ability ability) {
        var state = data(p);
        if (state == null || !inRound(p) || (engine.view().state() == RoundEngine.State.ACTIVE && !alive(p)))
            throw new IllegalArgumentException("Il giocatore deve partecipare al round.");
        if (state.granted.contains(ability)) return;
        if (state.granted.size() >= 33) throw new IllegalArgumentException("Inventario abilità pieno.");
        state.granted.add(ability);
        if (alive(p)) equipGrants(p);
        tell(p, "Abilità extra: " + ability.label);
    }
    private void equipGrants(Player p) {
        var granted = data(p).granted;
        for (int i = 0; i < granted.size(); i++) p.getInventory().setItem(i + 3, abilityItem(p, granted.get(i)));
    }
    ItemStack abilityItem(Player p, Ability a) {
        return item(p, a.item, a.label, a.id(), List.of(a.description, "Right click • " + a.cooldown + "s base cooldown"));
    }
    ItemStack killerItem(Player p) {
        var s = data(p); Ability selected = s.special(tick);
        var lore = new ArrayList<>(List.of("Left click: " + s.primary(tick).label, "Right click: " + selected.label,
                "Shift + right click / F: next special", selected.description));
        if (s.killer == Killer.HARKEN) lore.add("Shift + F: Enrage (35 Noise)");
        return Media.model(item(p, s.killer.item, s.killer.label + " • " + selected.label, "killer", lore),
                "killer/" + s.killer.name().toLowerCase(Locale.ROOT) + "_" + s.killer.specials.get(s.selected).id());
    }
    private ItemStack item(Player p, Material material, String label, String id, List<String> lore) {
        ItemStack item = new ItemStack(material); var meta = item.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.GOLD));
        meta.lore(lore.stream().map(line -> Component.text(line, NamedTextColor.GRAY)).toList());
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, p.getUniqueId().toString());
        if (media.loaded(p)) meta.setTooltipStyle(new NamespacedKey("dieofdeath", "dieofdeath"));
        item.setItemMeta(meta);
        return id.equals("killer") ? item : Media.model(item, "ability/" + id);
    }
    String itemId(Player p, ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        var data = item.getItemMeta().getPersistentDataContainer();
        if (!p.getUniqueId().toString().equals(data.get(ownerKey, PersistentDataType.STRING))) return null;
        return data.get(itemKey, PersistentDataType.STRING);
    }
    boolean arenaReady() {
        var lobby = lobby(); var killer = killerSpawn(); var civilians = civilianSpawns();
        return safe(lobby) && safe(killer) && !civilians.isEmpty()
                && civilians.size() == plugin.getConfig().getList("arena.civilians", List.of()).size()
                && civilians.stream().allMatch(l -> safe(l) && l.getWorld().equals(killer.getWorld()));
    }
    static boolean safe(Location l) {
        return l != null && l.getWorld() != null && l.getY() >= l.getWorld().getMinHeight() && l.getY() < l.getWorld().getMaxHeight() - 1
                && l.getBlock().isPassable() && l.clone().add(0, 1, 0).getBlock().isPassable();
    }
    String arenaProblem() {
        var missing = ArenaLocations.missingWorlds(plugin.getConfig());
        String loaded = String.join(", ", Bukkit.getWorlds().stream().map(World::getName).toList());
        if (!missing.isEmpty()) return "Mondo arena non caricato: " + String.join(", ", missing)
                + ". Mondi caricati: " + loaded + ". Se la mappa e' in uno di questi, usa /dod world <nome>.";
        return (arenaReady() ? "Arena pronta. " : "Configura spawn sicuri con setlobby, setkiller e addspawn. ") + "Mondi caricati: " + loaded;
    }
    Location lobby() { return ArenaLocations.read(plugin.getConfig().get("arena.lobby")); }
    Location killerSpawn() { return ArenaLocations.read(plugin.getConfig().get("arena.killer")); }
    List<Location> civilianSpawns() {
        return plugin.getConfig().getList("arena.civilians", List.of()).stream().map(ArenaLocations::read)
                .filter(Objects::nonNull).toList();
    }
    private void updateBar() {
        var v = engine.view();
        boolean activeLms = v.state() == RoundEngine.State.ACTIVE && v.lastMan();
        String phase = v.state().name();
        if (engine.preparingLastMan()) phase = "Preparazione LMS";
        if (activeLms) phase = lastStand.variant.title;
        bar.setTitle("Die of Death • " + phase + " • " + v.remaining() + "s • Civilians: " + v.count(RoundEngine.Role.CIVILIAN));
        bar.setColor(activeLms ? BarColor.YELLOW : BarColor.RED);
        int duration = Math.max(1, plugin.getConfig().getInt("round.duration-seconds"));
        bar.setProgress(Math.max(0, Math.min(1, (double)v.remaining() / duration)));
    }
    private void hud() {
        for (Player p : alivePlayersIncludingDraft()) {
            if (!alive(p)) continue;
            var s = data(p); if (s == null) continue;
            p.setExp((float)Math.max(0, Math.min(1, s.stamina / Math.max(1, s.maxStamina))));
            String label = "Stamina " + (int)s.stamina + "/" + (int)s.maxStamina;
            if (killer(p)) {
                Ability a = s.special(tick);
                label += " | " + a.label + ": " + abilities.cooldownLabel(p, a);
                if (s.killer == Killer.HARKEN) label += s.enragedUntil > tick
                        ? " | ENRAGED " + (s.enragedUntil - tick + 19) / 20 + "s"
                        : " | Noise " + (int) s.noise + (s.noise >= 35 ? " (Shift + F)" : "");
            } else for (Ability a : s.loadout) label += " | " + a.label + ": " + abilities.cooldownLabel(p, a);
            if (s.stunUntil > tick) label = "STUNNED | " + label;
            else if (s.lockUntil > tick) label = "EXHAUSTED | " + label;
            p.sendActionBar(Component.text(label, NamedTextColor.GOLD));
        }
    }
}
