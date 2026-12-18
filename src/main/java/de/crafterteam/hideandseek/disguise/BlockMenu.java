package de.crafterteam.hideandseek.disguise;

import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.util.Gui;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** Blockwahl in der Versteckphase: 6–10 Blöcke aus der Blockliste der Map. */
public final class BlockMenu {

    private BlockMenu() {
    }

    public static void open(Arena arena, Player p) {
        List<Material> blocks = arena.map().blocks();
        Gui gui = new Gui(3, arena.state().joinable() ? "<dark_gray>Wunschblock (Block-Pass)" : "<dark_gray>Wähle deinen Block");
        Disguise current = arena.disguises().get(p.getUniqueId());
        var gp = arena.gp(p.getUniqueId());
        Material chosen = current != null ? current.material() : gp != null ? gp.block : null;
        int[] slots = slots(blocks.size());
        for (int i = 0; i < blocks.size() && i < slots.length; i++) {
            Material m = blocks.get(i);
            boolean sel = chosen == m;
            ItemStack icon = Items.make(m.isItem() ? m : Material.PAPER, null,
                    (sel ? "<ok>▶ " : "<txt>") + Msg.pretty(m),
                    "<dim>Kommt auf der Map mehrfach vor", "", sel ? "<ok>Ausgewählt" : "<acc>Klicke zum Verwandeln");
            gui.set(slots[i], Items.glow(icon, sel), pl -> {
                arena.chooseBlock(pl, m);
                pl.closeInventory();
            });
        }
        gui.fill().open(p);
    }

    private static int[] slots(int n) {
        if (n <= 7) {
            int[] s = new int[n];
            int start = 10 + (7 - n) / 2;
            for (int i = 0; i < n; i++) s[i] = start + i;
            return s;
        }
        return new int[]{1, 2, 3, 4, 5, 6, 7, 11, 12, 13, 14, 15, 19, 20, 21, 22, 23, 24, 25};
    }
}
