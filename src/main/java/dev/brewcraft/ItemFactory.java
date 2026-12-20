package dev.brewcraft;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Создание и распознавание кастомных предметов. */
public final class ItemFactory {
    private record Def(Material material, String name, String model, List<String> lore) {}

    private final BrewCraft plugin;
    private final Map<String, Def> defs = new LinkedHashMap<>();

    public ItemFactory(BrewCraft plugin) {
        this.plugin = plugin;
        defs.put("grape_seeds", new Def(Material.WHEAT_SEEDS, "&5Саженец винограда", "grape_seeds",
                List.of("&7Сажайте на траву, землю или грядку.", "&7Куст можно собирать ПКМ — он снова зарастёт.")));
        defs.put("hop_seeds", new Def(Material.BEETROOT_SEEDS, "&aСемена хмеля", "hop_seeds",
                List.of("&7Сажайте только на грядку (вспаханная земля).")));
        defs.put("grapes", new Def(Material.MELON_SLICE, "&5Виноград", "grapes",
                List.of("&7Сырьё для вина.")));
        defs.put("hops", new Def(Material.SLIME_BALL, "&aХмель", "hops",
                List.of("&7Сырьё для пива.")));
        defs.put("barrel", new Def(Material.BARREL, "&6Бродильная бочка", "ferment_barrel",
                List.of("&7Положите ингредиенты, затем", "&7Shift + ПКМ пустой рукой — запуск брожения.",
                        "&7Потом ПКМ — забрать напиток (чем дольше", "&7ждёте после готовности, тем больше ★).")));
        defs.put("still", new Def(Material.FURNACE, "&6Самогонный аппарат", "still",
                List.of("&7Ставьте на горящий костёр.", "&7ПКМ бутылкой браги или напитка — перегонка.",
                        "&7ПКМ ещё раз — забрать дистиллят.")));
    }

    public Iterable<String> customIds() {
        return defs.keySet();
    }

    public boolean isCustomId(String id) {
        return defs.containsKey(id);
    }

    public static Component text(String legacy) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(legacy)
                .decoration(TextDecoration.ITALIC, false);
    }

    private NamespacedKey model(String m) {
        return new NamespacedKey(plugin, m);
    }

    /** Кастомный предмет (семена, продукты, бочка, аппарат). */
    public ItemStack custom(String id, int amount) {
        Def d = defs.get(id);
        if (d == null) return null;
        ItemStack it = new ItemStack(d.material(), amount);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(text(d.name()));
        List<Component> lore = new ArrayList<>();
        for (String l : d.lore()) lore.add(text(l));
        meta.lore(lore);
        meta.setItemModel(model(d.model()));
        meta.getPersistentDataContainer().set(Keys.ITEM, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    public static String starsText(int stars, int max) {
        if (max <= 1) return "";
        return "&6" + "★".repeat(stars) + "&8" + "☆".repeat(Math.max(0, max - stars));
    }

    /** Бутылка напитка. Базовый предмет — медовая бутылка (анимация питья), внешний вид задаёт модель. */
    public ItemStack drink(Drink d, int stars, int amount) {
        ItemStack it = new ItemStack(Material.HONEY_BOTTLE, amount);
        ItemMeta meta = it.getItemMeta();
        int maxStars = d.barrel() != null ? d.barrel().maxStars() : 1;
        meta.displayName(text(d.name()));
        List<Component> lore = new ArrayList<>();
        if (d.sober() > 0) lore.add(text("&aБезалкогольный &7— трезвит"));
        else lore.add(text("&7Крепость: &e" + (int) d.abv() + "%"));
        String st = starsText(stars, maxStars);
        if (!st.isEmpty()) lore.add(text("&7Выдержка: " + st));
        for (String l : d.lore()) lore.add(text(l));
        if (!d.drinkable()) lore.add(text("&cНепригодно для питья"));
        meta.lore(lore);
        meta.setItemModel(model(d.model()));
        meta.getPersistentDataContainer().set(Keys.DRINK, PersistentDataType.STRING, d.id());
        meta.getPersistentDataContainer().set(Keys.STARS, PersistentDataType.INTEGER, stars);
        it.setItemMeta(meta);
        return it;
    }

    public String customId(ItemStack s) {
        if (s == null || !s.hasItemMeta()) return null;
        return s.getItemMeta().getPersistentDataContainer().get(Keys.ITEM, PersistentDataType.STRING);
    }

    public String drinkId(ItemStack s) {
        if (s == null || !s.hasItemMeta()) return null;
        return s.getItemMeta().getPersistentDataContainer().get(Keys.DRINK, PersistentDataType.STRING);
    }

    public int stars(ItemStack s) {
        if (s == null || !s.hasItemMeta()) return 1;
        return s.getItemMeta().getPersistentDataContainer().getOrDefault(Keys.STARS, PersistentDataType.INTEGER, 1);
    }

    /** Ключ ингредиента для сравнения с рецептом. */
    public String keyOf(ItemStack s) {
        String d = drinkId(s);
        if (d != null) return "d-" + d;
        String c = customId(s);
        if (c != null) return c;
        return s.getType().name().toLowerCase(Locale.ROOT);
    }

    /** Красивое имя ключа ингредиента. */
    public String labelOf(String key) {
        if (key.startsWith("d-")) {
            Drink d = plugin.drinks().get(key.substring(2));
            return d != null ? d.name() : key;
        }
        Def def = defs.get(key);
        if (def != null) return def.name();
        return key.replace('_', ' ');
    }

    /** Выдать игроку предметы (разбивая на стаки), лишнее выбросить рядом. */
    public static void give(Player p, ItemStack template, int total) {
        while (total > 0) {
            int n = Math.min(total, template.getMaxStackSize());
            ItemStack s = template.clone();
            s.setAmount(n);
            for (ItemStack left : p.getInventory().addItem(s).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
            total -= n;
        }
    }
}
