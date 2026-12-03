package dev.dieofdeath.paper;

import dev.dieofdeath.core.RoundEngine.State;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.util.*;

final class Menus {
    static final class Holder implements InventoryHolder {
        final String type; final UUID owner; final Inventory inventory;
        final Map<Integer, Runnable> actions = new HashMap<>();
        Holder(String type, Player p, String title) {
            this(type, p, title, 27);
        }
        Holder(String type, Player p, String title, int size) {
            this.type = type; owner = p.getUniqueId();
            inventory = Bukkit.createInventory(this, size, Component.text(title));
        }
        @Override public Inventory getInventory() { return inventory; }
    }
    private final Game game;
    Menus(Game game) { this.game = game; }
    void draft(Player p) {
        var s = game.data(p); if (s == null || s.cards.isEmpty()) return;
        Holder menu = new Holder("draft", p, "Deck of Death — choose a card");
        for (int i = 0; i < 3; i++) {
            var pair = s.cards.get(i);
            menu.inventory.setItem(11 + i * 2, icon(Material.PAPER, "Card " + (i + 1) + ": " + pair.get(0).label + " + " + pair.get(1).label,
                    List.of(pair.get(0).description, pair.get(1).description, "Click to select"), "card/" + (i + 1)));
        }
        p.openInventory(menu.inventory);
    }
    void killers(Player p) {
        Holder menu = new Holder("killers", p, "Choose your killer");
        int index = 0;
        for (Killer k : Killer.values()) menu.inventory.setItem(10 + index++, icon(k.item, k.label,
                k.specials.stream().map(a -> a.label + ": " + a.description).toList(), "killer/" + k.name().toLowerCase(Locale.ROOT) + "_icon"));
        p.openInventory(menu.inventory);
    }
    void general(Player p) {
        Holder menu = new Holder("general", p, "Die of Death");
        command(menu, p, 10, Material.EMERALD, "join");
        command(menu, p, 11, Material.IRON_DOOR, "leave");
        command(menu, p, 12, Material.IRON_AXE, "killer");
        command(menu, p, 13, Material.PAPER, "choose");
        command(menu, p, 14, Material.CLOCK, "status");
        command(menu, p, 15, Material.BOOK, "abilities");
        command(menu, p, 16, Material.CHEST, "pack");
        command(menu, p, 22, Material.WRITABLE_BOOK, "help");
        if (p.hasPermission("dod.admin")) command(menu, p, 26, Material.COMMAND_BLOCK, "adminpanel");
        p.openInventory(menu.inventory);
    }
    void admin(Player p) {
        Holder menu = new Holder("admin", p, "Amministrazione");
        command(menu, p, 10, Material.EMERALD, "start");
        command(menu, p, 11, Material.REDSTONE_BLOCK, "stop");
        command(menu, p, 12, Material.CLOCK, "finish");
        action(menu, 14, Material.IRON_AXE, "Killer prioritario", null, () -> targets(p, null, 0));
        action(menu, 15, Material.ENCHANTED_BOOK, "Assegna abilità", null, () -> abilities(p));
        command(menu, p, 18, Material.COMPASS, "setlobby");
        command(menu, p, 19, Material.IRON_SWORD, "setkiller");
        command(menu, p, 20, Material.WHITE_BED, "addspawn");
        action(menu, 21, Material.BUCKET, "/dod clearspawns", null, () -> {
            Holder confirm = new Holder("admin", p, "Eliminare tutti gli spawn civili?");
            command(confirm, p, 11, Material.REDSTONE_BLOCK, "clearspawns");
            action(confirm, 15, Material.ARROW, "Annulla", null, () -> admin(p));
            p.openInventory(confirm.inventory);
        });
        command(menu, p, 22, Material.MAP, "world");
        action(menu, 23, Material.NAME_TAG, "Modalità", null, () -> options(p, false, 0));
        action(menu, 24, Material.GOLD_INGOT, "Evilness", null, () -> options(p, true, 0));
        p.openInventory(menu.inventory);
    }
    private void options(Player p, boolean evilness, int page) {
        List<String> options = (evilness
                ? Bukkit.getOnlinePlayers().stream().map(Player::getName)
                : game.engine.modeIds().stream()).sorted().toList();
        Holder menu = new Holder("admin", p, evilness ? "Evilness • scegli il giocatore" : "Modalità", 54);
        for (int i = page * 45; i < Math.min((page + 1) * 45, options.size()); i++) {
            String name = options.get(i);
            action(menu, i % 45, evilness ? Material.PLAYER_HEAD : Material.PAPER, name, null, () -> {
                if (evilness) {
                    p.closeInventory();
                    p.sendMessage(Component.text("/dod evilness " + name + " <valore>"));
                } else p.performCommand("dod mode " + name);
            });
        }
        navigation(menu, p, page, options.size(), next -> options(p, evilness, next));
    }
    private void abilities(Player p) {
        Holder menu = new Holder("admin", p, "Scegli un’abilità", 54);
        for (Ability a : Ability.values())
            action(menu, a.ordinal(), a.item, a.label, "ability/" + a.id(), () -> targets(p, a, 0));
        action(menu, 49, Material.ARROW, "Admin", null, () -> admin(p));
        p.openInventory(menu.inventory);
    }
    private void targets(Player p, Ability ability, int page) {
        var queued = game.engine.queued();
        boolean draft = game.engine.view().state() == State.DRAFT;
        List<? extends Player> targets = Bukkit.getOnlinePlayers().stream().filter(target -> queued.contains(target.getUniqueId()))
                .filter(target -> ability == null || game.alive(target)
                        || draft && game.inRound(target))
                .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        Holder menu = new Holder("admin", p, ability == null ? "Scegli il prossimo killer" : "Assegna " + ability.label, 54);
        for (int i = page * 45; i < Math.min((page + 1) * 45, targets.size()); i++) {
            Player target = targets.get(i);
            action(menu, i % 45, Material.PLAYER_HEAD, target.getName(), null, () -> {
                if (!target.isOnline()) throw new IllegalArgumentException("Il giocatore si è disconnesso.");
                if (ability == null) {
                    game.engine.prioritizeKiller(target.getUniqueId());
                    Game.tell(p, target.getName() + " sarà il killer del prossimo round assegnato.");
                } else {
                    game.grant(target, ability);
                    Game.tell(p, ability.label + " assegnata a " + target.getName() + ".");
                }
                admin(p);
            });
        }
        navigation(menu, p, page, targets.size(), next -> targets(p, ability, next));
    }
    private void navigation(Holder menu, Player p, int page, int count, java.util.function.IntConsumer open) {
        if (page > 0) action(menu, 45, Material.ARROW, "Pagina precedente", null, () -> open.accept(page - 1));
        if ((page + 1) * 45 < count) action(menu, 53, Material.ARROW, "Pagina successiva", null, () -> open.accept(page + 1));
        action(menu, 49, Material.ARROW, "Admin", null, () -> admin(p));
        p.openInventory(menu.inventory);
    }
    private void command(Holder menu, Player p, int slot, Material material, String command) {
        action(menu, slot, material, "/dod " + command, null, () -> {
            p.closeInventory();
            p.performCommand("dod " + command);
        });
    }
    private void action(Holder menu, int slot, Material material, String label, String model, Runnable callback) {
        menu.inventory.setItem(slot, icon(material, label, List.of(), model));
        menu.actions.put(slot, callback);
    }
    void click(Player p, Holder holder, int slot) {
        if (!holder.owner.equals(p.getUniqueId()) || p.getOpenInventory().getTopInventory().getHolder() != holder) return;
        if (holder.type.equals("admin") && !p.hasPermission("dod.admin")) return;
        if (!holder.type.equals("admin") && !p.hasPermission("dod.play")) return;
        Runnable action = holder.actions.get(slot);
        if (action != null) { action.run(); return; }
        if (holder.type.equals("draft")) {
            if (slot == 11 || slot == 13 || slot == 15) game.choose(p, (slot - 11) / 2 + 1);
        } else if (holder.type.equals("killers") && slot >= 10 && slot < 10 + Killer.values().length) {
            if (game.inRound(p)) throw new IllegalArgumentException("Choose a killer between rounds.");
            Killer k = Killer.values()[slot - 10]; game.store.killer(p.getUniqueId(), k); game.save();
            Game.tell(p, "Preferred killer: " + k.label); p.closeInventory();
        }
    }
    private ItemStack icon(Material material, String label, List<String> lines, String model) {
        ItemStack item = new ItemStack(material); var meta = item.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.GOLD));
        meta.lore(lines.stream().map(line -> Component.text(line, NamedTextColor.GRAY)).toList()); item.setItemMeta(meta); return model == null ? item : Media.model(item, model);
    }
}
