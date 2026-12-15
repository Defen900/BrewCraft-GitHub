package dev.brewcraft;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Питьё бутылок. Базовый предмет — медовая бутылка, поэтому игра сама показывает анимацию питья. */
public final class DrinkListener implements Listener {
    private final BrewCraft plugin;

    public DrinkListener(BrewCraft plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        String id = plugin.items().drinkId(e.getItem());
        if (id == null) return;
        // отменяем ванильный эффект медовой бутылки — всё делаем сами
        e.setCancelled(true);

        Drink d = plugin.drinks().get(id);
        Player p = e.getPlayer();
        if (d == null) return;
        if (!d.drinkable()) {
            p.sendActionBar(ItemFactory.text("&cЭто нельзя пить"));
            return;
        }

        int stars = plugin.items().stars(e.getItem());
        if (p.getGameMode() != GameMode.CREATIVE) {
            EquipmentSlot hand = e.getHand();
            ItemStack cur = p.getInventory().getItem(hand);
            if (cur != null && !cur.getType().isAir()) {
                ItemStack c = cur.clone();
                c.setAmount(c.getAmount() - 1);
                p.getInventory().setItem(hand, c.getAmount() > 0 ? c : null);
            }
            ItemFactory.give(p, new ItemStack(Material.GLASS_BOTTLE), 1);
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1f, 1f);
        plugin.drunk().drink(p, d, stars);
    }
}
