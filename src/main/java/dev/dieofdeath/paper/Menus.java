package dev.dieofdeath.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.util.*;

final class Menus {
    static final class Holder implements InventoryHolder {
        final String type; final UUID owner; final Inventory inventory;
        Holder(String type, Player p, String title) {
            this.type = type; owner = p.getUniqueId();
            inventory = Bukkit.createInventory(this, 27, Component.text(title));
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
    void click(Player p, Holder holder, int slot) {
        if (!holder.owner.equals(p.getUniqueId())) return;
        if (holder.type.equals("draft")) {
            if (slot == 11 || slot == 13 || slot == 15) game.choose(p, (slot - 11) / 2 + 1);
        } else if (slot >= 10 && slot < 10 + Killer.values().length) {
            if (game.inRound(p)) throw new IllegalArgumentException("Choose a killer between rounds.");
            Killer k = Killer.values()[slot - 10]; game.store.killer(p.getUniqueId(), k); game.save();
            Game.tell(p, "Preferred killer: " + k.label); p.closeInventory();
        }
    }
    private ItemStack icon(Material material, String label, List<String> lines, String model) {
        ItemStack item = new ItemStack(material); var meta = item.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.GOLD));
        meta.lore(lines.stream().map(line -> Component.text(line, NamedTextColor.GRAY)).toList()); item.setItemMeta(meta); return Media.model(item, model);
    }
}
