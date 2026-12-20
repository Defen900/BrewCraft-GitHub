package dev.brewcraft;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class BrewCommand implements TabExecutor {
    private final BrewCraft plugin;

    public BrewCommand(BrewCraft plugin) {
        this.plugin = plugin;
    }

    private void msg(CommandSender s, String legacy) {
        s.sendMessage(ItemFactory.text(legacy));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            msg(sender, "&6BrewCraft &7— &e/bc recipes [стр] &7(рецепты), &e/bc list &7(напитки), &e/bc journal &7(дегустации, похмелье)");
            if (sender.hasPermission("brewcraft.admin")) {
                msg(sender, "&7Админ: &e/bc give <игрок> <id> [кол-во] [★] &7, &e/bc reload&7, &e/bc sober <игрок>&7, &e/bc drunk <игрок> <число>&7, &e/bc wild [радиус]");
            }
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> {
                msg(sender, "&6Напитки:");
                for (Drink d : plugin.drinks().all()) {
                    msg(sender, " &e" + d.id() + " &7— " + d.name() + " &7(" + (d.sober() > 0 ? "безалкогольный" : (int) d.abv() + "%") + ")");
                }
                return true;
            }
            case "recipes" -> {
                List<String> lines = new ArrayList<>();
                lines.add("&6Рецепты бочки &7(ингредиенты кладутся в бочку, запуск — Shift+ПКМ пустой рукой):");
                for (Drink d : plugin.drinks().all()) {
                    Drink.BarrelRecipe r = d.barrel();
                    if (r == null) continue;
                    String ing = r.ingredients().entrySet().stream()
                            .map(en -> "&f" + plugin.items().labelOf(en.getKey()) + " &7×" + en.getValue())
                            .collect(Collectors.joining("&7, "));
                    lines.add(" " + d.name() + "&7: " + ing + " &7→ ×" + r.yield() + ", " + r.minutes() + " мин");
                }
                lines.add("&6Перегонка &7(аппарат на горящем костре, ПКМ бутылкой в руке; костёр душ быстрее, лава/магма — ещё быстрее, но с потерями):");
                for (Drink d : plugin.drinks().all()) {
                    if (d.distill() == null) continue;
                    Drink out = plugin.drinks().get(d.distill().result());
                    if (out == null) continue;
                    lines.add(" " + d.name() + " &7→ " + out.name());
                }
                final int pageSize = 14;
                int pages = Math.max(1, (lines.size() + pageSize - 1) / pageSize);
                int page = Math.max(1, Math.min(pages, a.length > 1 ? parse(a[1], 1) : 1));
                msg(sender, "&8—— &6Рецепты &7(стр. " + page + "/" + pages + ", &e/bc recipes <стр>&7) &8——");
                for (int k = (page - 1) * pageSize; k < Math.min(lines.size(), page * pageSize); k++) {
                    msg(sender, lines.get(k));
                }
                return true;
            }
            case "journal" -> {
                if (!(sender instanceof Player pl)) {
                    msg(sender, "&cТолько для игрока.");
                    return true;
                }
                var tasted = plugin.drunk().tasted(pl);
                long total = plugin.drinks().all().stream().filter(Drink::alcoholic).count();
                long have = plugin.drinks().all().stream().filter(d -> d.alcoholic() && tasted.contains(d.id())).count();
                msg(sender, "&8—— &6Журнал дегустаций &7(" + have + "/" + total + ") &8——");
                for (Drink d : plugin.drinks().all()) {
                    if (!d.alcoholic()) continue;
                    boolean ok = tasted.contains(d.id());
                    msg(sender, ok ? " &a✔ " + d.name() : " &8✘ ???  &8(" + d.id() + ")");
                }
                msg(sender, "&7Толерантность: &e" + plugin.drunk().tolerancePercent(pl) + "%"
                        + " &7| Опьянение: &e" + (int) plugin.drunk().level(pl)
                        + (plugin.drunk().isHungover(pl) ? " &7| &8Похмелье: " + plugin.drunk().hangoverLeftSeconds(pl) + " с" : ""));
                return true;
            }
            default -> {}
        }

        if (!sender.hasPermission("brewcraft.admin")) {
            msg(sender, "&cНет прав.");
            return true;
        }

        switch (sub) {
            case "reload" -> {
                plugin.reloadConfig();
                plugin.drinks().load();
                msg(sender, "&aПерезагружено.");
            }
            case "give" -> {
                if (a.length < 3) {
                    msg(sender, "&c/bc give <игрок> <id> [кол-во] [★]");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    msg(sender, "&cИгрок не найден.");
                    return true;
                }
                int amount = a.length > 3 ? parse(a[3], 1) : 1;
                int stars = a.length > 4 ? parse(a[4], 1) : 1;
                String id = a[2].toLowerCase(Locale.ROOT);
                ItemStack template;
                Drink d = plugin.drinks().get(id);
                if (d != null) template = plugin.items().drink(d, Math.max(1, stars), 1);
                else template = plugin.items().custom(id, 1);
                if (template == null) {
                    msg(sender, "&cНеизвестный id. Предметы: " + ids());
                    return true;
                }
                final int amt = Math.max(1, amount);
                // выдача — в потоке региона игрока (требование Folia)
                t.getScheduler().run(plugin, task -> ItemFactory.give(t, template, amt), null);
                msg(sender, "&aВыдано " + t.getName() + ": " + id + " ×" + amt);
            }
            case "wild" -> {
                if (!(sender instanceof Player pl)) {
                    msg(sender, "&cТолько для игрока.");
                    return true;
                }
                int radius = Math.max(1, Math.min(8, a.length > 1 ? parse(a[1], 3) : 3));
                var w = pl.getWorld();
                int pcx = pl.getLocation().getBlockX() >> 4, pcz = pl.getLocation().getBlockZ() >> 4;
                int n = 0;
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        int cx = pcx + dx, cz = pcz + dz;
                        if (!w.isChunkLoaded(cx, cz)) continue;
                        n++;
                        plugin.getServer().getRegionScheduler().run(plugin, w, cx, cz,
                                task -> plugin.wild().populate(w, cx, cz, 3.0));
                    }
                }
                msg(sender, "&aДикие заросли добавлены в загруженных чанках: " + n);
            }
            case "sober" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : (sender instanceof Player p ? p : null);
                if (t == null) {
                    msg(sender, "&c/bc sober <игрок>");
                    return true;
                }
                t.getScheduler().run(plugin, task -> plugin.drunk().sober(t), null);
                msg(sender, "&a" + t.getName() + " трезвеет.");
            }
            case "drunk" -> {
                if (a.length < 3) {
                    msg(sender, "&c/bc drunk <игрок> <число>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    msg(sender, "&cИгрок не найден.");
                    return true;
                }
                double v = parse(a[2], 0);
                t.getScheduler().run(plugin, task -> plugin.drunk().set(t, v), null);
                msg(sender, "&aУровень опьянения " + t.getName() + " = " + (int) v);
            }
            default -> msg(sender, "&cНеизвестная подкоманда.");
        }
        return true;
    }

    private static int parse(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private String ids() {
        List<String> all = new ArrayList<>();
        plugin.items().customIds().forEach(all::add);
        plugin.drinks().all().forEach(d -> all.add(d.id()));
        return String.join(", ", all);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(List.of("list", "recipes", "journal"));
            if (sender.hasPermission("brewcraft.admin")) out.addAll(List.of("give", "reload", "sober", "drunk", "wild"));
        } else if (a.length == 2 && sender.hasPermission("brewcraft.admin")) {
            Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
        } else if (a.length == 3 && a[0].equalsIgnoreCase("give")) {
            plugin.items().customIds().forEach(out::add);
            plugin.drinks().all().forEach(d -> out.add(d.id()));
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).collect(Collectors.toList());
    }
}
