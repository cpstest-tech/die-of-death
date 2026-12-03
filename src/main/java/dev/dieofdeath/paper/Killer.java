package dev.dieofdeath.paper;

import java.util.List;
import org.bukkit.Material;
import static dev.dieofdeath.paper.Ability.*;

public enum Killer {
    PURSUER("Pursuer", Material.IRON_AXE, List.of(CLEAVE, HOWL, STALK), .22f),
    BADWARE("Badware", Material.OBSERVER, List.of(FIREWALL_BYPASS, BOLT, RIFT), .19f),
    ARTFUL("Artful", Material.BLAZE_ROD, List.of(IMPLEMENT, COPYWRITE, REPURPOSE), .18f),
    KILLDROID("Killdroid", Material.FIRE_CHARGE, List.of(FLIGHT, DEPLOY, DETONATE), .19f),
    HARKEN("Harken", Material.ECHO_SHARD, List.of(REPRESS, AGITATION, IMMOLATE), .21f);
    public final String label;
    public final Material item;
    public final List<Ability> specials;
    public final float speed;
    Killer(String label, Material item, List<Ability> specials, float speed) {
        this.label = label; this.item = item; this.specials = specials; this.speed = speed;
    }
    public Ability primary() { return this == KILLDROID ? EJECT : this == HARKEN ? STAB : SWING; }
}
