package dev.brewcraft;

import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Опьянение. Уровень хранится в PDC игрока, затухание и эффекты — на планировщике сущности игрока
 * (EntityScheduler), поэтому всё корректно работает на Folia.
 */
public final class DrunkManager implements Listener {
    private final BrewCraft plugin;
    private final Map<UUID, Double> levels = new ConcurrentHashMap<>();

    public DrunkManager(BrewCraft plugin) {
        this.plugin = plugin;
    }

    public double level(Player p) {
        return levels.getOrDefault(p.getUniqueId(), 0.0);
    }

    public void set(Player p, double value) {
        double v = Math.max(0, Math.min(150, value));
        levels.put(p.getUniqueId(), v);
        p.getPersistentDataContainer().set(Keys.DRUNK, PersistentDataType.DOUBLE, v);
    }

    /** Выпить напиток: добавляет опьянение и накладывает эффекты напитка. */
    public void drink(Player p, Drink d, int stars) {
        double add = d.abv() * plugin.getConfig().getDouble("drunk.strength", 0.8);
        set(p, level(p) + add);
        double q = 1.0 + 0.25 * (stars - 1);
        for (Drink.EffectDef ef : d.effects()) {
            p.addPotionEffect(new PotionEffect(ef.type(), (int) (ef.ticks() * q), ef.amplifier(), false, true, true));
        }
        apply(p, level(p));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        levels.put(p.getUniqueId(), p.getPersistentDataContainer().getOrDefault(Keys.DRUNK, PersistentDataType.DOUBLE, 0.0));
        // раз в 5 секунд: падение опьянения + эффекты. Задача привязана к игроку и сама отменится при выходе.
        p.getScheduler().runAtFixedRate(plugin, task -> tick(p), null, 100L, 100L);
        sendPack(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Double v = levels.remove(p.getUniqueId());
        if (v != null) p.getPersistentDataContainer().set(Keys.DRUNK, PersistentDataType.DOUBLE, v);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        set(e.getPlayer(), 0);
    }

    private void tick(Player p) {
        double lv = level(p);
        if (lv <= 0) return;
        lv = Math.max(0, lv - plugin.getConfig().getDouble("drunk.decay-per-5s", 1.0));
        set(p, lv);
        apply(p, lv);
    }

    private void effect(Player p, String key, int ticks, int amp) {
        PotionEffectType t = Registry.EFFECT.get(NamespacedKey.minecraft(key));
        if (t != null) p.addPotionEffect(new PotionEffect(t, ticks, amp, true, false, false));
    }

    private void apply(Player p, double lv) {
        var cfg = plugin.getConfig();
        double nausea = cfg.getDouble("drunk.nausea-at", 25);
        double slow = cfg.getDouble("drunk.slow-at", 45);
        double blind = cfg.getDouble("drunk.blind-at", 65);
        double pass = cfg.getDouble("drunk.pass-out-at", 90);

        if (lv >= pass) {
            effect(p, "blindness", 200, 0);
            effect(p, "slowness", 200, 3);
            effect(p, "nausea", 300, 0);
            effect(p, "weakness", 200, 1);
            set(p, pass - 25); // чуть "протрезвел", чтобы не лежать вечно
            p.sendActionBar(ItemFactory.text("&4Вас вырубило..."));
            return;
        }
        if (lv >= blind) {
            effect(p, "darkness", 160, 0);
            effect(p, "slowness", 160, 1);
            effect(p, "nausea", 200, 0);
            p.sendActionBar(ItemFactory.text("&cВ глазах темнеет"));
        } else if (lv >= slow) {
            effect(p, "slowness", 160, 0);
            effect(p, "nausea", 200, 0);
            p.sendActionBar(ItemFactory.text("&6Ноги заплетаются"));
        } else if (lv >= nausea) {
            effect(p, "nausea", 160, 0);
            p.sendActionBar(ItemFactory.text("&eВы пьяны"));
        } else if (lv >= 8) {
            p.sendActionBar(ItemFactory.text("&aВы навеселе"));
        }
    }

    private void sendPack(Player p) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("resource-pack.enabled", false)) return;
        String url = cfg.getString("resource-pack.url", "");
        String sha1 = cfg.getString("resource-pack.sha1", "");
        if (url == null || url.isBlank() || sha1 == null || sha1.isBlank()) return;
        try {
            ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(
                    UUID.nameUUIDFromBytes("brewcraft-pack".getBytes()), URI.create(url), sha1);
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                    .packs(info)
                    .required(cfg.getBoolean("resource-pack.required", false))
                    .replace(true)
                    .build());
        } catch (Exception ex) {
            plugin.getLogger().warning("Не удалось отправить ресурспак: " + ex.getMessage());
        }
    }
}
