package dev.brewcraft;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DrinkRegistry {
    private final BrewCraft plugin;
    private volatile Map<String, Drink> drinks = new LinkedHashMap<>();

    public DrinkRegistry(BrewCraft plugin) {
        this.plugin = plugin;
    }

    public void load() {
        Map<String, Drink> loaded = new LinkedHashMap<>();
        File file = new File(plugin.getDataFolder(), "drinks.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = cfg.getConfigurationSection("drinks");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) continue;
                try {
                    loaded.put(id, parse(id, s));
                } catch (Exception ex) {
                    plugin.getLogger().warning("Ошибка в напитке '" + id + "': " + ex.getMessage());
                }
            }
        }
        this.drinks = loaded;
        plugin.getLogger().info("Загружено напитков: " + loaded.size());
    }

    private Drink parse(String id, ConfigurationSection s) {
        List<Drink.EffectDef> effects = new ArrayList<>();
        for (String raw : s.getStringList("effects")) {
            String[] p = raw.split(":");
            PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(p[0].trim().toLowerCase(Locale.ROOT)));
            if (type == null) {
                plugin.getLogger().warning("Неизвестный эффект '" + p[0] + "' у напитка " + id);
                continue;
            }
            int ticks = p.length > 1 ? Integer.parseInt(p[1].trim()) : 100;
            int amp = p.length > 2 ? Integer.parseInt(p[2].trim()) : 0;
            effects.add(new Drink.EffectDef(type, ticks, amp));
        }

        Drink.BarrelRecipe barrel = null;
        ConfigurationSection b = s.getConfigurationSection("barrel");
        if (b != null) {
            Map<String, Integer> ing = new LinkedHashMap<>();
            ConfigurationSection is = b.getConfigurationSection("ingredients");
            if (is != null) {
                for (String k : is.getKeys(false)) ing.put(k.toLowerCase(Locale.ROOT), is.getInt(k));
            }
            barrel = new Drink.BarrelRecipe(ing, b.getInt("minutes", 10), b.getInt("yield", 4),
                    b.getInt("aging-step-minutes", 0), Math.max(1, b.getInt("max-stars", 1)));
        }

        Drink.Distill distill = null;
        ConfigurationSection d = s.getConfigurationSection("distill");
        if (d != null) {
            distill = new Drink.Distill(d.getString("result", id), d.getInt("seconds-per-bottle", 8),
                    d.getDouble("ratio", 0.5));
        }

        return new Drink(id, s.getString("name", id), s.getString("model", id), s.getDouble("abv", 5),
                s.getBoolean("drinkable", true), s.getStringList("lore"), effects, barrel, distill,
                Math.max(0, s.getDouble("sober", 0)), s.getBoolean("cure", false));
    }

    public Drink get(String id) {
        return id == null ? null : drinks.get(id);
    }

    public Collection<Drink> all() {
        return drinks.values();
    }
}
