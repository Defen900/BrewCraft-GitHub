package dev.brewcraft;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Чоканье: Shift + ПКМ по другому игроку, когда у обоих в основной руке бутылка с напитком.
 * Оба получают короткую регенерацию. Бутылки не тратятся.
 * <p>
 * Folia: клик обрабатывается в потоке региона кликнувшего. Мы трогаем собеседника (инвентарь, эффекты)
 * только если он принадлежит тому же региону — иначе просто просим подойти ближе.
 */
public final class ToastListener implements Listener {
    private final BrewCraft plugin;
    private final Map<UUID, Long> cooldown = new ConcurrentHashMap<>();

    public ToastListener(BrewCraft plugin) {
        this.plugin = plugin;
    }

    private Drink held(Player p) {
        return plugin.drinks().get(plugin.items().drinkId(p.getInventory().getItemInMainHand()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onToast(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!(e.getRightClicked() instanceof Player target)) return;
        Player p = e.getPlayer();
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("toast.enabled", true) || !p.isSneaking()) return;
        if (held(p) == null) return;
        e.setCancelled(true);

        if (!plugin.getServer().isOwnedByCurrentRegion(target)) {
            p.sendActionBar(ItemFactory.text("&7Подойдите ближе, чтобы чокнуться"));
            return;
        }
        if (held(target) == null) {
            p.sendActionBar(ItemFactory.text("&7У &f" + target.getName() + " &7в руке нет напитка"));
            return;
        }

        long now = System.currentTimeMillis();
        long cd = (long) (cfg.getDouble("toast.cooldown-seconds", 30) * 1000);
        Long a = cooldown.get(p.getUniqueId());
        Long b = cooldown.get(target.getUniqueId());
        if ((a != null && now - a < cd) || (b != null && now - b < cd)) {
            p.sendActionBar(ItemFactory.text("&7Вы недавно чокались — подождите немного"));
            return;
        }
        cooldown.put(p.getUniqueId(), now);
        cooldown.put(target.getUniqueId(), now);

        PotionEffectType regen = Registry.EFFECT.get(NamespacedKey.minecraft("regeneration"));
        int ticks = cfg.getInt("toast.regen-ticks", 120);
        for (Player who : new Player[]{p, target}) {
            if (regen != null) who.addPotionEffect(new PotionEffect(regen, ticks, 0, false, true, true));
        }
        var mid = p.getLocation().add(target.getLocation()).multiply(0.5).add(0, 1.4, 0);
        p.getWorld().playSound(mid, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.6f);
        p.getWorld().spawnParticle(Particle.HEART, mid, 6, 0.4, 0.3, 0.4);
        p.sendMessage(ItemFactory.text("&6Вы чокнулись с &e" + target.getName() + "&6. &fЗа здоровье!"));
        target.sendMessage(ItemFactory.text("&6" + p.getName() + " &6чокнулся с вами. &fЗа здоровье!"));
    }
}
