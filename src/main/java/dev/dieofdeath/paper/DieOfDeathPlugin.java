package dev.dieofdeath.paper;

import dev.dieofdeath.core.GameMode;
import dev.dieofdeath.core.RoundEngine;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

public class DieOfDeathPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private Game game;
    @Override public void reloadConfig() {
        try { ArenaLocations.migrate(getDataFolder().toPath().resolve("config.yml")); }
        catch (java.io.IOException e) { throw new IllegalStateException("Cannot migrate arena locations; original config is preserved", e); }
        super.reloadConfig();
    }
    @Override public void onEnable() {
        saveDefaultConfig();
        try {
            validate(); game = new Game(this);
            if (!ArenaLocations.missingWorlds(getConfig()).isEmpty()) getLogger().warning(game.arenaProblem());
            getServer().getPluginManager().registerEvents(new GameListener(game), this);
            var command = Objects.requireNonNull(getCommand("dod")); command.setExecutor(this); command.setTabCompleter(this);
            for (var world : Bukkit.getWorlds()) for (var entity : world.getEntities()) if (game.abilities.utility(entity) || game.lobbyDisplay.tagged(entity)) entity.remove();
            for (Player p : Bukkit.getOnlinePlayers()) game.recover(p);
            // External plugins may register special modes during their onEnable before this task executes.
            getServer().getScheduler().runTask(this, () -> {
                try { game.engine.selectMode(getConfig().getString("round.default-mode", "classic")); }
                catch (IllegalArgumentException ex) { getLogger().warning(ex.getMessage() + "; using classic"); }
            });
            game.startScheduler(); getLogger().info("DieOfDeath enabled. Configure with /dod setlobby, setkiller, addspawn.");
        } catch (RuntimeException ex) {
            getLogger().log(java.util.logging.Level.SEVERE, "Could not enable DieOfDeath", ex);
            getServer().getPluginManager().disablePlugin(this);
        }
    }
    @Override public void onDisable() { if (game != null) game.shutdown(); }
    /** Public extension point. Call from the main server thread; declare depend: [DieOfDeath]. */
    public void registerGameMode(GameMode mode) { requireMainThread(); game.engine.register(mode); }
    public RoundEngine.View round() { return game.engine.view(); }
    public void selectGameMode(String id) { requireMainThread(); game.engine.selectMode(id); }
    private void requireMainThread() { if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Use the server thread"); }
    private void validate() {
        for (String key : List.of("combat.civilian-health", "combat.killer-health", "combat.swing-damage")) {
            double value = getConfig().getDouble(key); if (!Double.isFinite(value) || value <= 0 || value > 1024) throw new IllegalArgumentException(key + " must be between 0 and 1024");
        }
        for (String key : List.of("survival-per-minute", "round-survived", "successful-support", "successful-stun", "computer-destroyed")) {
            double value = getConfig().getDouble("evilness." + key); if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid evilness award: " + key);
        }
        for (Ability a : Ability.values()) {
            double value = getConfig().getDouble("abilities." + a.id() + ".cooldown", a.cooldown);
            if (!Double.isFinite(value) || value < .05 || value > 3600) throw new IllegalArgumentException("Invalid cooldown: " + a.id());
        }
    }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        try {
            if (Set.of("adminpanel", "start", "stop", "finish", "setlobby", "setkiller", "addspawn", "clearspawns", "mode", "evilness", "world").contains(sub)) {
                if (!sender.hasPermission("dod.admin")) throw new IllegalArgumentException("You need dod.admin.");
                admin(sender, sub, args); return true;
            }
            if (!sender.hasPermission("dod.play")) throw new IllegalArgumentException("You need dod.play.");
            switch (sub) {
                case "menu" -> game.menus.general(player(sender));
                case "join" -> game.join(player(sender));
                case "leave" -> game.leave(player(sender));
                case "pack" -> game.media.offer(player(sender), true);
                case "choose" -> { if (args.length < 2) game.menus.draft(player(sender)); else game.choose(player(sender), Integer.parseInt(args[1])); }
                case "killer" -> {
                    Player p = player(sender);
                    if (game.inRound(p)) throw new IllegalArgumentException("Choose a killer between rounds.");
                    if (args.length < 2) game.menus.killers(p);
                    else {
                        Killer k = Killer.valueOf(args[1].toUpperCase(Locale.ROOT));
                        game.store.killer(p.getUniqueId(), k); game.save(); Game.tell(p, "Preferred killer: " + k.label);
                    }
                }
                case "status" -> {
                    var v = game.engine.view(); sender.sendMessage("Die of Death: " + v.state() + " | " + v.remaining() + "s | mode " + v.mode() + " | queued " + game.engine.queued().size());
                    if (sender instanceof Player p) sender.sendMessage(String.format(Locale.ROOT, "Your Evilness: %.2f", game.evilness.get(p.getUniqueId())));
                    if (sender.hasPermission("dod.admin")) sender.sendMessage(game.arenaProblem());
                }
                case "abilities" -> {
                    sender.sendMessage("Civilians: right click each ability item. Killers: left click primary, right click selected special, shift+right click or F to cycle.");
                    sender.sendMessage("Stamina is shown in the XP bar. /dod killer selects your preferred killer before a round.");
                }
                default -> {
                    sender.sendMessage("/dod menu | join | leave | killer [name] | choose [1-3] | status | abilities | pack");
                    if (sender.hasPermission("dod.admin")) sender.sendMessage("Admin: adminpanel | finish | setlobby | setkiller | addspawn | clearspawns | world [nome] | start | stop | mode <id> | evilness <online-player> <amount>");
                }
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            sender.sendMessage("Die of Death: " + (e.getMessage() == null ? "Invalid command arguments." : e.getMessage()));
        }
        return true;
    }
    private void admin(CommandSender sender, String sub, String[] args) {
        switch (sub) {
            case "adminpanel" -> game.menus.admin(player(sender));
            case "finish" -> {
                if (!game.engine.finishEarly()) throw new IllegalArgumentException("No active round.");
                game.handleEvents();
            }
            case "world" -> {
                if (args.length == 1) { sender.sendMessage(game.arenaProblem()); return; }
                if (args.length != 2) throw new IllegalArgumentException("/dod world <nome-mondo-caricato>");
                if (game.engine.view().state() != RoundEngine.State.WAITING || !game.engine.queued().isEmpty())
                    throw new IllegalArgumentException("Ferma i round e svuota la coda prima di cambiare mondo.");
                ArenaLocations.changeWorld(getConfig(), args[1]); saveConfig();
                sender.sendMessage("Mondo arena: " + args[1] + ". " + game.arenaProblem());
            }
            case "start" -> {
                if (!game.arenaReady()) throw new IllegalArgumentException(game.arenaProblem());
                boolean skipped = game.engine.skipDraft();
                if (!skipped && !game.engine.forceStart())
                    throw new IllegalArgumentException("Need the minimum number of queued players, and no active round.");
                game.running = true; game.handleEvents(); sender.sendMessage(skipped ? "Round started." : "Round draft started.");
            }
            case "stop" -> { game.running = false; game.engine.stop(); game.handleEvents(); sender.sendMessage("Rounds stopped. /dod start resumes."); }
            case "mode" -> {
                if (args.length != 2) throw new IllegalArgumentException("/dod mode <" + String.join("|", game.engine.modeIds()) + ">");
                game.engine.selectMode(args[1]); sender.sendMessage("Mode: " + args[1]);
            }
            case "evilness" -> {
                if (args.length != 3) throw new IllegalArgumentException("/dod evilness <online-player> <nonnegative amount>");
                Player target = Bukkit.getPlayerExact(args[1]); if (target == null) throw new IllegalArgumentException("Player must be online.");
                game.evilness.set(target.getUniqueId(), Double.parseDouble(args[2])); game.save(); sender.sendMessage("Evilness updated.");
            }
            default -> {
                if (game.engine.view().state() != RoundEngine.State.WAITING) throw new IllegalArgumentException("Stop rounds and wait for cleanup before changing spawns.");
                if (sub.equals("clearspawns")) getConfig().set("arena.civilians", List.of());
                else {
                    Player p = player(sender); Location at = p.getLocation();
                    if (!Game.safe(at) || !at.clone().subtract(0, .1, 0).getBlock().getType().isSolid()) throw new IllegalArgumentException("Stand on solid ground with two clear blocks of headroom.");
                    switch (sub) {
                        case "setlobby" -> getConfig().set("arena.lobby", ArenaLocations.write(at));
                        case "setkiller" -> getConfig().set("arena.killer", ArenaLocations.write(at));
                        case "addspawn" -> { var list = new ArrayList<Object>(getConfig().getList("arena.civilians", List.of())); list.add(ArenaLocations.write(at)); getConfig().set("arena.civilians", list); }
                        default -> throw new IllegalArgumentException("Unknown admin command.");
                    }
                }
                saveConfig(); sender.sendMessage("Saved " + sub + ". Arena ready: " + game.arenaReady());
            }
        }
    }
    private Player player(CommandSender sender) {
        if (sender instanceof Player p) return p; throw new IllegalArgumentException("Run this command in game.");
    }
    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = List.of();
        if (args.length == 1) {
            var list = new ArrayList<>(List.of("menu", "join", "leave", "killer", "choose", "status", "abilities", "pack", "help"));
            if (sender.hasPermission("dod.admin")) list.addAll(List.of("adminpanel", "start", "stop", "finish", "setlobby", "setkiller", "addspawn", "clearspawns", "mode", "evilness", "world"));
            result = list;
        } else if (args.length == 2 && args[0].equalsIgnoreCase("killer")) result = Arrays.stream(Killer.values()).map(k -> k.name().toLowerCase(Locale.ROOT)).toList();
        else if (args.length == 2 && args[0].equalsIgnoreCase("choose")) result = List.of("1", "2", "3");
        else if (args.length == 2 && args[0].equalsIgnoreCase("mode") && sender.hasPermission("dod.admin")) result = new ArrayList<>(game.engine.modeIds());
        else if (args.length == 2 && args[0].equalsIgnoreCase("evilness") && sender.hasPermission("dod.admin")) result = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        else if (args.length == 2 && args[0].equalsIgnoreCase("world") && sender.hasPermission("dod.admin")) result = Bukkit.getWorlds().stream().map(World::getName).toList();
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return result.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
