package dev.brewcraft;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Виноград и хмель как самостоятельные растения: НЕ ванильные блоки, а пара сущностей.
 * <ul>
 *   <li>{@link Interaction} — невидимый хитбокс (по нему кликают и бьют), в его PDC лежит всё состояние;</li>
 *   <li>{@link ItemDisplay} — внешний вид (модель из ресурспака, своя на каждую стадию роста).</li>
 * </ul>
 * Из-за этого ванильные ягодные кусты и свёкла остаются нетронутыми, а у наших растений свои модели.
 * Рост считается по времени (мс в PDC, без глобальных планировщиков), тикает раз в 10 с на планировщике
 * самой сущности — так что всё Folia-совместимо. Все методы вызывать в потоке региона растения.
 */
public final class PlantManager implements Listener {
    public static final int MAX_STAGE = 3;

    /** Описание культуры. */
    public record Type(String id, String seedId, String produceId, boolean perennial, int ripeStage,
                       Set<Material> soils, Set<Material> survives, Material legacyBlock, double defaultMinutes) {
        /** Имя модели в ресурспаке (assets/brewcraft/items/&lt;имя&gt;.json). */
        public String model(int stage) {
            return id + "_stage" + stage;
        }
    }

    private final BrewCraft plugin;
    private final Map<String, Type> byId = new HashMap<>();
    private final Map<String, Type> bySeed = new HashMap<>();

    public PlantManager(BrewCraft plugin) {
        this.plugin = plugin;

        Set<Material> vineSoil = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT, Material.PODZOL,
                Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.FARMLAND, Material.MOSS_BLOCK);
        // Виноград: многолетний (после сбора возвращается в стадию 1 и растёт заново), спелый с 2-й стадии
        add(new Type("grape", "grape_seeds", "grapes", true, 2, vineSoil, vineSoil,
                Material.SWEET_BERRY_BUSH, 12));
        // Хмель: однолетний, сажать на грядку; если грядка высохла и стала землёй — растение не гибнет
        add(new Type("hop", "hop_seeds", "hops", false, 3, EnumSet.of(Material.FARMLAND),
                EnumSet.of(Material.FARMLAND, Material.DIRT), Material.BEETROOTS, 10));
    }

    private void add(Type t) {
        byId.put(t.id(), t);
        bySeed.put(t.seedId(), t);
    }

    // ------------------------------------------------------------------ доступ

    public Type type(String id) {
        return id == null ? null : byId.get(id);
    }

    public Type bySeed(String seedId) {
        return seedId == null ? null : bySeed.get(seedId);
    }

    /** Культура этого хитбокса или null, если это не наше растение. */
    public Type typeOf(Entity e) {
        if (!(e instanceof Interaction)) return null;
        return type(e.getPersistentDataContainer().get(Keys.PLANT, PersistentDataType.STRING));
    }

    public int stage(Interaction hit) {
        return hit.getPersistentDataContainer().getOrDefault(Keys.P_STAGE, PersistentDataType.INTEGER, 0);
    }

    /** Растение в этой клетке (хитбокс целиком лежит внутри блока) или null. */
    public Interaction find(Block b) {
        Collection<Entity> list = b.getWorld().getNearbyEntities(BoundingBox.of(b),
                en -> en instanceof Interaction
                        && en.getPersistentDataContainer().has(Keys.PLANT, PersistentDataType.STRING));
        for (Entity en : list) return (Interaction) en;
        return null;
    }

    private ItemDisplay findDisplay(Block b) {
        Collection<Entity> list = b.getWorld().getNearbyEntities(BoundingBox.of(b),
                en -> en instanceof ItemDisplay
                        && en.getPersistentDataContainer().has(Keys.P_VIS, PersistentDataType.STRING));
        for (Entity en : list) return (ItemDisplay) en;
        return null;
    }

    // ------------------------------------------------------------------ создание

    /** Посадить растение в клетку b (она должна быть свободна). Вызывать в потоке региона блока. */
    public Interaction spawn(Block b, Type t, int stage) {
        final int st = Math.max(0, Math.min(MAX_STAGE, stage));
        World w = b.getWorld();
        Location base = new Location(w, b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
        Interaction hit = w.spawn(base, Interaction.class, i -> {
            i.setInteractionWidth(0.7f);
            i.setInteractionHeight(height(st));
            i.setResponsive(true);
            i.setPersistent(true);
            PersistentDataContainer pdc = i.getPersistentDataContainer();
            pdc.set(Keys.PLANT, PersistentDataType.STRING, t.id());
            pdc.set(Keys.P_STAGE, PersistentDataType.INTEGER, st);
            pdc.set(Keys.P_START, PersistentDataType.LONG, System.currentTimeMillis());
        });
        spawnDisplay(b, t, st);
        startTicker(hit);
        return hit;
    }

    private static float height(int stage) {
        return 0.4f + 0.15f * stage;
    }

    private ItemStack visual(Type t, int stage) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, t.model(stage)));
        it.setItemMeta(meta);
        return it;
    }

    private void spawnDisplay(Block b, Type t, int stage) {
        // случайный поворот, чтобы грядки не выглядели как под линейку
        Location l = new Location(b.getWorld(), b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5,
                ThreadLocalRandom.current().nextFloat() * 90f, 0f);
        b.getWorld().spawn(l, ItemDisplay.class, d -> {
            d.setItemStack(visual(t, stage));
            d.setPersistent(true);
            d.getPersistentDataContainer().set(Keys.P_VIS, PersistentDataType.STRING, t.id());
        });
    }

    // ------------------------------------------------------------------ рост

    private long stageMillis(Type t) {
        double minutes = plugin.getConfig().getDouble("plants." + t.id() + ".stage-minutes", t.defaultMinutes());
        double scale = Math.max(0.01, plugin.getConfig().getDouble("time-scale", 1.0));
        return Math.max(1000L, (long) (minutes * 60_000.0 / scale));
    }

    private void startTicker(Interaction hit) {
        long delay = 100L + ThreadLocalRandom.current().nextInt(100);
        hit.getScheduler().runAtFixedRate(plugin, task -> {
            if (!hit.isValid()) {
                task.cancel();
                return;
            }
            tick(hit);
        }, null, delay, 200L);
    }

    /** Раз в ~10 секунд: проверка опоры, рост по времени, починка модели. */
    private void tick(Interaction hit) {
        Type t = typeOf(hit);
        if (t == null) return;
        Block b = hit.getLocation().getBlock();

        // растение не может висеть в воздухе, в воде или внутри блока
        boolean spaceOk = b.getType().isAir() || (b.isPassable() && !b.isLiquid());
        boolean soilOk = t.survives().contains(b.getRelative(BlockFace.DOWN).getType());
        if (!spaceOk || !soilOk) {
            uproot(hit, true);
            return;
        }

        PersistentDataContainer pdc = hit.getPersistentDataContainer();
        int stage = stage(hit);
        long now = System.currentTimeMillis();
        long start = pdc.getOrDefault(Keys.P_START, PersistentDataType.LONG, now);
        long dur = stageMillis(t);
        boolean changed = false;
        while (stage < MAX_STAGE && now - start >= dur) {
            stage++;
            start += dur;
            changed = true;
        }
        if (changed) {
            pdc.set(Keys.P_STAGE, PersistentDataType.INTEGER, stage);
            pdc.set(Keys.P_START, PersistentDataType.LONG, stage >= MAX_STAGE ? now : start);
            hit.setInteractionHeight(height(stage));
        }

        ItemDisplay d = findDisplay(b);
        if (d == null) spawnDisplay(b, t, stage);          // модель пропала (например, /kill) — вернуть
        else if (changed) d.setItemStack(visual(t, stage));
    }

    /** Перевести растение на стадию stage и обнулить таймер стадии. */
    public void setStage(Interaction hit, Type t, int stage) {
        int st = Math.max(0, Math.min(MAX_STAGE, stage));
        PersistentDataContainer pdc = hit.getPersistentDataContainer();
        pdc.set(Keys.P_STAGE, PersistentDataType.INTEGER, st);
        pdc.set(Keys.P_START, PersistentDataType.LONG, System.currentTimeMillis());
        hit.setInteractionHeight(height(st));
        Block b = hit.getLocation().getBlock();
        ItemDisplay d = findDisplay(b);
        if (d == null) spawnDisplay(b, t, st);
        else d.setItemStack(visual(t, st));
    }

    /** Костная мука: +1 стадия. */
    public void bonemeal(Interaction hit) {
        Type t = typeOf(hit);
        if (t == null) return;
        int stage = stage(hit);
        if (stage >= MAX_STAGE) return;
        setStage(hit, t, stage + 1);
        Location c = hit.getLocation().add(0, 0.4, 0);
        c.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, c, 8, 0.3, 0.3, 0.3);
    }

    // ------------------------------------------------------------------ сбор / ломание

    /** ПКМ по спелому многолетнему растению (виноград): урожай, куст отрастает заново. */
    public void harvest(Interaction hit) {
        Type t = typeOf(hit);
        if (t == null || !t.perennial()) return;
        int stage = stage(hit);
        if (stage < t.ripeStage()) return;
        int amount = 1 + ThreadLocalRandom.current().nextInt(stage == MAX_STAGE ? 3 : 2);
        Location loc = hit.getLocation();
        drop(loc, plugin.items().custom(t.produceId(), amount));
        setStage(hit, t, 1);
        loc.getWorld().playSound(loc, Sound.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 1f, 1f);
    }

    /** Игрок сломал растение (удар по хитбоксу). */
    public void breakByPlayer(Interaction hit, boolean creative) {
        Type t = typeOf(hit);
        if (t == null) return;
        boolean ripe = stage(hit) >= t.ripeStage();
        Location loc = hit.getLocation();
        removePlant(hit);
        loc.getWorld().playSound(loc, Sound.BLOCK_CROP_BREAK, 1f, 1f);
        if (creative) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        drop(loc, plugin.items().custom(t.seedId(), 1 + (ripe && r.nextBoolean() ? 1 : 0)));
        if (ripe) drop(loc, plugin.items().custom(t.produceId(), 1 + r.nextInt(3)));
    }

    /** Растение погибло само (убрали землю, залило водой): падает один саженец. */
    public void uproot(Interaction hit, boolean dropSeed) {
        Type t = typeOf(hit);
        Location loc = hit.getLocation();
        removePlant(hit);
        if (dropSeed && t != null) drop(loc, plugin.items().custom(t.seedId(), 1));
    }

    private void removePlant(Interaction hit) {
        ItemDisplay d = findDisplay(hit.getLocation().getBlock());
        if (d != null) d.remove();
        hit.remove();
    }

    private void drop(Location base, ItemStack stack) {
        if (stack == null) return;
        base.getWorld().dropItemNaturally(base.clone().add(0, 0.3, 0), stack);
    }

    // ------------------------------------------------------------------ события

    /** После загрузки чанка у растений надо заново запустить таймеры (планировщик сущности не переживает выгрузку). */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        boolean has = false;
        for (Entity en : e.getEntities()) {
            if (typeOf(en) != null) {
                has = true;
                break;
            }
        }
        if (!has) return;
        Chunk chunk = e.getChunk();
        plugin.getServer().getRegionScheduler().run(plugin, chunk.getWorld(), chunk.getX(), chunk.getZ(), task -> {
            for (Entity en : chunk.getEntities()) {
                if (typeOf(en) != null) startTicker((Interaction) en);
            }
        });
    }

    /** Миграция: старые посадки (ванильный куст ягод / свёкла с меткой в чанке) превращаются в новые растения. */
    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        if (e.isNewChunk()) return;
        Chunk chunk = e.getChunk();
        plugin.getServer().getRegionScheduler().run(plugin, chunk.getWorld(), chunk.getX(), chunk.getZ(),
                task -> migrate(chunk));
    }

    private void migrate(Chunk chunk) {
        if (!chunk.getPersistentDataContainer().has(Keys.CROPS, PersistentDataType.STRING)) return;
        for (String entry : plugin.crops().drain(chunk)) {
            try {
                int eq = entry.indexOf('=');
                String[] xyz = entry.substring(0, eq).split(",");
                Type t = type(entry.substring(eq + 1));
                if (t == null) continue;
                Block b = chunk.getWorld().getBlockAt(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]),
                        Integer.parseInt(xyz[2]));
                if (b.getType() != t.legacyBlock()) continue;   // блок уже убрали — переносить нечего
                int age = b.getBlockData() instanceof Ageable a ? a.getAge() : 0;
                b.setType(Material.AIR, false);
                if (find(b) == null) spawn(b, t, age);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Не удалось перенести старое растение: " + entry);
            }
        }
    }
}
