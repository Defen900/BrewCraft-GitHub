package dev.brewcraft;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.advancement.Advancement;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Опьянение и всё, что с ним связано: толерантность, похмелье, закуска, шатание, тошнота,
 * невнятная речь в чате и журнал дегустаций.
 * <p>
 * Уровень хранится в PDC игрока, затухание и эффекты — на планировщике сущности игрока
 * (EntityScheduler), поэтому всё корректно работает на Folia. Обработчики событий, трогающие игрока,
 * выполняются в потоке его региона; чат (AsyncChatEvent) только читает потокобезопасные карты.
 */
public final class DrunkManager implements Listener {
    private static final PersistentDataType<String, String> STR = PersistentDataType.STRING;
    private static final PersistentDataType<Double, Double> DBL = PersistentDataType.DOUBLE;
    private static final String[] HANGOVER_EFFECTS = {"weakness", "mining_fatigue", "hunger"};

    private final BrewCraft plugin;
    private final Random rnd = new Random();
    private final Map<UUID, Double> levels = new ConcurrentHashMap<>();
    /** Максимум опьянения за текущую «пьянку» — от него зависит сила похмелья. */
    private final Map<UUID, Double> peaks = new ConcurrentHashMap<>();
    private final Map<UUID, Double> tolerance = new ConcurrentHashMap<>();
    /** Когда (мс) закончится похмелье. */
    private final Map<UUID, Long> hangover = new ConcurrentHashMap<>();

    public DrunkManager(BrewCraft plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ состояние

    public double level(Player p) {
        return levels.getOrDefault(p.getUniqueId(), 0.0);
    }

    public void set(Player p, double value) {
        double v = Math.max(0, Math.min(150, value));
        levels.put(p.getUniqueId(), v);
        peaks.merge(p.getUniqueId(), v, Double::max);
        p.getPersistentDataContainer().set(Keys.DRUNK, DBL, v);
    }

    /** Полностью протрезветь (команда, смерть): без похмелья. */
    public void sober(Player p) {
        set(p, 0);
        peaks.remove(p.getUniqueId());
        cureHangover(p);
    }

    /** Снизить опьянение (закуска, молоко, квас). Похмелья при этом не будет. */
    public void reduce(Player p, double amount) {
        double v = Math.max(0, level(p) - amount);
        set(p, v);
        if (v <= 0) peaks.remove(p.getUniqueId());
    }

    public double tolerance(Player p) {
        return tolerance.getOrDefault(p.getUniqueId(), 0.0);
    }

    /** Толерантность в процентах от максимума (для /bc journal). */
    public int tolerancePercent(Player p) {
        double max = plugin.getConfig().getDouble("tolerance.max", 60);
        return max <= 0 ? 0 : (int) Math.round(Math.min(max, tolerance(p)) / max * 100);
    }

    public boolean isHungover(Player p) {
        Long until = hangover.get(p.getUniqueId());
        return until != null && until > System.currentTimeMillis();
    }

    public long hangoverLeftSeconds(Player p) {
        Long until = hangover.get(p.getUniqueId());
        return until == null ? 0 : Math.max(0, (until - System.currentTimeMillis()) / 1000);
    }

    private void setTolerance(Player p, double v) {
        double max = plugin.getConfig().getDouble("tolerance.max", 60);
        double c = Math.max(0, Math.min(max, v));
        tolerance.put(p.getUniqueId(), c);
        p.getPersistentDataContainer().set(Keys.TOLERANCE, DBL, c);
    }

    private double toleranceReduction(Player p) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("tolerance.enabled", true)) return 0;
        double max = cfg.getDouble("tolerance.max", 60);
        if (max <= 0) return 0;
        return cfg.getDouble("tolerance.max-reduction", 0.5) * (Math.min(max, tolerance(p)) / max);
    }

    // ------------------------------------------------------------------ питьё

    /** Выпить напиток: опьянение, эффекты, толерантность, клин клином, журнал дегустаций. */
    public void drink(Player p, Drink d, int stars) {
        var cfg = plugin.getConfig();

        if (d.sober() > 0) {
            reduce(p, d.sober());
            p.sendActionBar(ItemFactory.text("&aВы немного протрезвели"));
        } else if (d.abv() > 0) {
            // клин клином: крепкий напиток прогоняет похмелье
            if (isHungover(p) && d.abv() >= cfg.getDouble("hangover.cure-abv", 10)) {
                cureHangover(p);
                p.sendMessage(ItemFactory.text("&6Клин клином — похмелье как рукой сняло."));
            }
            double add = d.abv() * cfg.getDouble("drunk.strength", 0.8) * (1.0 - toleranceReduction(p));
            set(p, level(p) + add);
            if (cfg.getBoolean("tolerance.enabled", true)) {
                setTolerance(p, tolerance(p) + d.abv() * cfg.getDouble("tolerance.gain-per-abv", 0.05));
            }
        }
        if (d.cure() && cureHangover(p)) {
            p.sendMessage(ItemFactory.text("&aПохмелье отпустило."));
        }

        double q = 1.0 + 0.25 * (stars - 1);
        for (Drink.EffectDef ef : d.effects()) {
            p.addPotionEffect(new PotionEffect(ef.type(), (int) (ef.ticks() * q), ef.amplifier(), false, true, true));
        }
        taste(p, d);
        apply(p, level(p));
    }

    // ------------------------------------------------------------------ события

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        double lv = pdc.getOrDefault(Keys.DRUNK, DBL, 0.0);
        levels.put(p.getUniqueId(), lv);
        if (lv > 0) peaks.put(p.getUniqueId(), lv);
        tolerance.put(p.getUniqueId(), pdc.getOrDefault(Keys.TOLERANCE, DBL, 0.0));
        // раз в 5 секунд: падение опьянения + эффекты. Задача привязана к игроку и сама отменится при выходе.
        p.getScheduler().runAtFixedRate(plugin, task -> tick(p), null, 100L, 100L);
        sendPack(p);
        // старые записи журнала -> достижения (если датапак установлен)
        p.getScheduler().runDelayed(plugin, task -> syncAdvancements(p), null, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Double v = levels.remove(id);
        if (v != null) p.getPersistentDataContainer().set(Keys.DRUNK, DBL, v);
        Double t = tolerance.remove(id);
        if (t != null) p.getPersistentDataContainer().set(Keys.TOLERANCE, DBL, t);
        peaks.remove(id);
        hangover.remove(id);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        sober(e.getPlayer());
    }

    /** Закуска и молоко снижают опьянение. Наши напитки сюда не попадают (их отменяет DrinkListener). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        ItemStack it = e.getItem();
        if (plugin.items().drinkId(it) != null) return;
        Player p = e.getPlayer();
        var cfg = plugin.getConfig();

        if (it.getType() == Material.MILK_BUCKET) {
            double m = cfg.getDouble("drunk.milk-sober", 20);
            if (m > 0 && (level(p) > 0 || isHungover(p))) {
                reduce(p, m);
                cureHangover(p);
                p.sendActionBar(ItemFactory.text("&fМолоко помогло: вы заметно трезвее"));
            }
            return;
        }
        if (!cfg.getBoolean("snacks.enabled", true) || level(p) <= 0 || !it.getType().isEdible()) return;
        double v = cfg.getDouble("snacks.foods." + it.getType().name().toLowerCase(Locale.ROOT),
                cfg.getDouble("snacks.default", 3));
        if (v <= 0) return;
        reduce(p, v);
        p.sendActionBar(ItemFactory.text("&7Закусили — хмель немного отпустило"));
    }

    /** Невнятная речь: у пьяного игрока буквы в чате «плывут». */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("slur-chat.enabled", true)) return;
        double lv = level(e.getPlayer());
        if (lv < cfg.getDouble("slur-chat.at", 40)) return;
        String plain = PlainTextComponentSerializer.plainText().serialize(e.message());
        e.message(Component.text(slur(plain, lv)));
    }

    private String slur(String s, double lv) {
        double chance = Math.min(0.6, 0.12 + (lv - 40) / 120.0);
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            sb.append(c);
            if (Character.isLetter(c) && rnd.nextDouble() < chance) {
                int r = rnd.nextInt(3);
                if (r == 0) sb.append(c);              // растянули букву
                else if (r == 1) sb.append(Character.toLowerCase(c));
            }
        }
        if (rnd.nextDouble() < 0.35) sb.append(" *ик*");
        return sb.toString();
    }

    // ------------------------------------------------------------------ тики

    private void tick(Player p) {
        var cfg = plugin.getConfig();
        UUID id = p.getUniqueId();

        // толерантность медленно падает
        double t = tolerance(p);
        if (t > 0) setTolerance(p, t - cfg.getDouble("tolerance.decay-per-5s", 0.02));
        // похмелье истекло само
        Long until = hangover.get(id);
        if (until != null && until <= System.currentTimeMillis()) hangover.remove(id);

        double lv = level(p);
        if (lv <= 0) return;
        lv = Math.max(0, lv - cfg.getDouble("drunk.decay-per-5s", 1.0));
        set(p, lv);
        if (lv <= 0) {
            endDrunk(p);
            return;
        }
        apply(p, lv);
    }

    /** Игрок полностью протрезвел сам — может начаться похмелье. */
    private void endDrunk(Player p) {
        Double peak = peaks.remove(p.getUniqueId());
        var cfg = plugin.getConfig();
        if (peak == null || !cfg.getBoolean("hangover.enabled", true)) return;
        double min = cfg.getDouble("hangover.min-peak", 40);
        if (peak < min) return;
        double sec = cfg.getDouble("hangover.base-seconds", 60) + (peak - min) * cfg.getDouble("hangover.seconds-per-point", 2);
        sec = Math.min(sec, cfg.getDouble("hangover.max-seconds", 300));
        int ticks = (int) (sec * 20);
        for (String key : HANGOVER_EFFECTS) {
            PotionEffectType type = type(key);
            if (type != null) p.addPotionEffect(new PotionEffect(type, ticks, 0, false, true, true));
        }
        hangover.put(p.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
        p.sendMessage(ItemFactory.text("&8Похмелье... Слабость, голова гудит (&7" + (int) sec
                + " с&8). Помогут квас, молоко или «клин клином»."));
    }

    /** Снять похмелье. true — если оно действительно было. */
    private boolean cureHangover(Player p) {
        if (hangover.remove(p.getUniqueId()) == null) return false;
        for (String key : HANGOVER_EFFECTS) {
            PotionEffectType type = type(key);
            if (type != null) p.removePotionEffect(type);
        }
        return true;
    }

    private static PotionEffectType type(String key) {
        return Registry.EFFECT.get(NamespacedKey.minecraft(key));
    }

    private void effect(Player p, String key, int ticks, int amp) {
        PotionEffectType t = type(key);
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
        stumble(p, lv);
        vomit(p, lv);
    }

    /** Пьяного шатает: случайный толчок в сторону. */
    private void stumble(Player p, double lv) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("stumble.enabled", true) || lv < cfg.getDouble("stumble.at", 45)) return;
        if (p.isInsideVehicle() || p.isFlying() || p.isGliding() || p.isSwimming()) return;
        if (rnd.nextDouble() > cfg.getDouble("stumble.chance", 0.5)) return;
        double a = rnd.nextDouble() * Math.PI * 2;
        double s = cfg.getDouble("stumble.strength", 0.3);
        p.setVelocity(p.getVelocity().add(new Vector(Math.cos(a) * s, 0.12, Math.sin(a) * s)));
    }

    /** При сильном опьянении может стошнить: теряется сытость. */
    private void vomit(Player p, double lv) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("vomit.enabled", true) || lv < cfg.getDouble("vomit.at", 65)) return;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        if (rnd.nextDouble() > cfg.getDouble("vomit.chance", 0.25)) return;
        p.setFoodLevel(Math.max(0, p.getFoodLevel() - cfg.getInt("vomit.food-loss", 4)));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_FOX_SPIT, 1f, 0.6f);
        p.sendActionBar(ItemFactory.text("&2Вас стошнило..."));
    }

    // ------------------------------------------------------------------ журнал дегустаций

    /** id напитков, которые игрок уже пробовал. */
    public Set<String> tasted(Player p) {
        String raw = p.getPersistentDataContainer().getOrDefault(Keys.TASTED, STR, "");
        return raw.isEmpty() ? new LinkedHashSet<>() : new LinkedHashSet<>(Arrays.asList(raw.split(",")));
    }

    private void taste(Player p, Drink d) {
        if (!d.alcoholic()) return;
        Set<String> set = tasted(p);
        if (!set.add(d.id())) return;
        p.getPersistentDataContainer().set(Keys.TASTED, STR, String.join(",", set));

        var cfg = plugin.getConfig();
        int xp = (int) Math.round(cfg.getDouble("tasting.xp-per-new-drink", 5) + d.abv() / 5.0);
        if (xp > 0) p.giveExp(xp);

        long total = plugin.drinks().all().stream().filter(Drink::alcoholic).count();
        long have = set.stream().filter(id -> {
            Drink x = plugin.drinks().get(id);
            return x != null && x.alcoholic();
        }).count();
        boolean adv = grant(p, d.id());
        if (adv) {
            p.sendActionBar(ItemFactory.text("&6" + d.name() + " &7(" + have + "/" + total + ") &a+" + xp + " оп."));
        } else {
            p.sendMessage(ItemFactory.text("&6Журнал дегустаций: &e" + d.name() + " &7(" + have + "/" + total
                    + ") &a+" + xp + " оп."));
        }
        if (total > 0 && have >= total) {
            grant(p, "sommelier");
            p.giveExp(cfg.getInt("tasting.complete-reward-xp", 500));
            p.sendMessage(ItemFactory.text("&6&lСомелье! &eВы попробовали ВСЕ напитки. Награда получена."));
            p.getWorld().playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
    }

    // ------------------------------------------------------------------ достижения

    /**
     * Выдать достижение brewcraft:tasting/<name> (датапак BrewCraft-Advancements.zip).
     * true — достижение существует (и теперь выдано); false — датапак не установлен или отключено в конфиге.
     */
    private boolean grant(Player p, String name) {
        if (!plugin.getConfig().getBoolean("tasting.advancements", true)) return false;
        Advancement adv = Bukkit.getAdvancement(new NamespacedKey("brewcraft", "tasting/" + name));
        if (adv == null) return false;
        var progress = p.getAdvancementProgress(adv);
        if (!progress.isDone()) progress.awardCriteria("tasted");
        return true;
    }

    private void syncAdvancements(Player p) {
        Set<String> set = tasted(p);
        for (String id : set) grant(p, id);
        long total = plugin.drinks().all().stream().filter(Drink::alcoholic).count();
        long have = set.stream().filter(id -> {
            Drink x = plugin.drinks().get(id);
            return x != null && x.alcoholic();
        }).count();
        if (total > 0 && have >= total) grant(p, "sommelier");
    }

    // ------------------------------------------------------------------ ресурспак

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
