package dev.brewcraft;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Furnace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;

/**
 * Бродильная бочка (BARREL) и самогонный аппарат (FURNACE).
 * Состояние хранится в PDC самого блока и считается по времени (System.currentTimeMillis),
 * поэтому никаких таймеров не нужно — работает при любых выгрузках чанков и полностью безопасно для Folia.
 */
public final class MachineListener implements Listener {
    private static final PersistentDataType<String, String> STR = PersistentDataType.STRING;
    private static final PersistentDataType<Long, Long> LONG = PersistentDataType.LONG;
    private static final PersistentDataType<Integer, Integer> INT = PersistentDataType.INTEGER;

    private final BrewCraft plugin;

    public MachineListener(BrewCraft plugin) {
        this.plugin = plugin;
    }

    private double timeScale() {
        return Math.max(0.01, plugin.getConfig().getDouble("time-scale", 1.0));
    }

    // ------------------------------------------------------------------ установка / слом

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        String id = plugin.items().customId(e.getItemInHand());
        if (!"barrel".equals(id) && !"still".equals(id)) return;
        Block b = e.getBlockPlaced();
        BlockState st = b.getState();
        if (st instanceof TileState ts) {
            ts.getPersistentDataContainer().set(Keys.BLOCK, STR, id);
            ts.update(true);
        }
        plugin.visuals().spawn(b, id);
    }

    /**
     * Модель аппарата выше одного блока (~1.8): нижняя часть закрывает ванильную печь, верхняя —
     * перегонный куб с трубкой. Поэтому над аппаратом должно быть свободно, иначе модель врежется
     * в соседний блок.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceCheck(BlockPlaceEvent e) {
        if (!"still".equals(plugin.items().customId(e.getItemInHand()))) return;
        Block above = e.getBlockPlaced().getRelative(BlockFace.UP);
        if (!above.getType().isAir()) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(ItemFactory.text("&cНад аппаратом нужен свободный блок — он выше обычного"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        String type = BlockVisuals.machineType(b);
        if (type == null) return;
        e.setDropItems(false);
        plugin.visuals().remove(b);
        if (e.getPlayer().getGameMode() == GameMode.CREATIVE) return;

        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().dropItemNaturally(loc, plugin.items().custom(type, 1));

        // если внутри уже готовый напиток — не теряем его
        BlockState st = b.getState();
        if (!(st instanceof TileState ts)) return;
        PersistentDataContainer pdc = ts.getPersistentDataContainer();
        long now = System.currentTimeMillis();
        if (type.equals("barrel") && pdc.has(Keys.B_STATE, STR)) {
            long end = pdc.getOrDefault(Keys.B_START, LONG, 0L) + pdc.getOrDefault(Keys.B_DUR, LONG, 0L);
            Drink d = plugin.drinks().get(pdc.get(Keys.B_RESULT, STR));
            if (d != null && now >= end) {
                dropBottles(b, plugin.items().drink(d, starsFor(d, now - end), 1),
                        pdc.getOrDefault(Keys.B_COUNT, INT, 0));
            }
        } else if (type.equals("still") && pdc.has(Keys.S_STATE, STR)) {
            Drink d = plugin.drinks().get(pdc.get(Keys.S_RESULT, STR));
            if (d != null && now >= pdc.getOrDefault(Keys.S_END, LONG, 0L)) {
                dropBottles(b, plugin.items().drink(d, 1, 1), pdc.getOrDefault(Keys.S_COUNT, INT, 0));
            }
        }
    }

    private void dropBottles(Block b, ItemStack template, int total) {
        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        while (total > 0) {
            int n = Math.min(total, template.getMaxStackSize());
            ItemStack s = template.clone();
            s.setAmount(n);
            b.getWorld().dropItemNaturally(loc, s);
            total -= n;
        }
    }

    /** Взрывы не ломают наши машины. */
    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> BlockVisuals.machineType(b) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> BlockVisuals.machineType(b) != null);
    }

    // ------------------------------------------------------------------ взаимодействие

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        String type = BlockVisuals.machineType(b);
        if (type == null) return;
        if (e.useInteractedBlock() == Event.Result.DENY) return;

        Player p = e.getPlayer();
        ItemStack inHand = p.getInventory().getItemInMainHand();
        // Shift + блок в руке = обычная постановка блока рядом
        if (p.isSneaking() && !inHand.getType().isAir() && inHand.getType().isBlock()) return;

        if (type.equals("barrel")) barrel(e, b, p, inHand);
        else still(e, b, p, inHand);
    }

    // ------------------------------------------------------------------ БОЧКА

    private int starsFor(Drink d, long extraMs) {
        Drink.BarrelRecipe r = d.barrel();
        if (r == null || r.maxStars() <= 1 || r.agingStepMinutes() <= 0) return 1;
        long step = (long) (r.agingStepMinutes() * 60_000L / timeScale());
        return (int) Math.min(r.maxStars(), 1 + Math.max(0, extraMs) / Math.max(1, step));
    }

    private void barrel(PlayerInteractEvent e, Block b, Player p, ItemStack inHand) {
        Barrel st = (Barrel) b.getState();
        PersistentDataContainer pdc = st.getPersistentDataContainer();
        long now = System.currentTimeMillis();

        // --- идёт брожение / готово ---
        if (pdc.has(Keys.B_STATE, STR)) {
            e.setCancelled(true);
            long start = pdc.getOrDefault(Keys.B_START, LONG, now);
            long dur = pdc.getOrDefault(Keys.B_DUR, LONG, 0L);
            long end = start + dur;
            Drink d = plugin.drinks().get(pdc.get(Keys.B_RESULT, STR));
            int count = pdc.getOrDefault(Keys.B_COUNT, INT, 0);
            if (d == null) { // напиток удалили из конфига
                clearBarrel(pdc);
                st.update(true);
                return;
            }
            if (now < end) {
                int pct = (int) Math.min(100, (now - start) * 100 / Math.max(1, dur));
                p.sendActionBar(ItemFactory.text("&6Брожение: &e" + pct + "% &7— осталось &e" + fmt(end - now)
                        + " &7(" + d.name() + "&7 ×" + count + ")"));
                return;
            }
            int stars = starsFor(d, now - end);
            ItemFactory.give(p, plugin.items().drink(d, stars, 1), count);
            clearBarrel(pdc);
            st.update(true);
            p.sendActionBar(ItemFactory.text("&aВы достали: " + d.name() + " &7×" + count + " "
                    + ItemFactory.starsText(stars, d.barrel() != null ? d.barrel().maxStars() : 1)));
            b.getWorld().playSound(b.getLocation(), Sound.BLOCK_BARREL_OPEN, 1f, 1f);
            return;
        }

        // --- пустая бочка: Shift + ПКМ пустой рукой = запуск, иначе обычное открытие ---
        if (p.isSneaking() && inHand.getType().isAir()) {
            e.setCancelled(true);
            startBarrel(b, st, pdc, p, now);
        } else {
            p.sendActionBar(ItemFactory.text("&7Положите ингредиенты, затем &eShift+ПКМ &7пустой рукой — запуск"));
        }
    }

    private void startBarrel(Block b, Barrel st, PersistentDataContainer pdc, Player p, long now) {
        Inventory inv = st.getSnapshotInventory();
        Map<String, Integer> have = new HashMap<>();
        for (ItemStack s : inv.getContents()) {
            if (s != null && !s.getType().isAir()) have.merge(plugin.items().keyOf(s), s.getAmount(), Integer::sum);
        }
        if (have.isEmpty()) {
            p.sendActionBar(ItemFactory.text("&cБочка пуста. Загрузите ингредиенты (ПКМ без Shift)."));
            return;
        }

        Drink found = null;
        int batches = 0;
        int maxBatches = Math.max(1, plugin.getConfig().getInt("max-batches", 6));
        for (Drink d : plugin.drinks().all()) {
            Drink.BarrelRecipe r = d.barrel();
            if (r == null || r.ingredients().isEmpty()) continue;
            if (!r.ingredients().keySet().containsAll(have.keySet())) continue; // в бочке лишнее
            int n = Integer.MAX_VALUE;
            for (Map.Entry<String, Integer> en : r.ingredients().entrySet()) {
                n = Math.min(n, have.getOrDefault(en.getKey(), 0) / Math.max(1, en.getValue()));
            }
            if (n >= 1) {
                found = d;
                batches = Math.min(n, maxBatches);
                break;
            }
        }
        if (found == null) {
            p.sendActionBar(ItemFactory.text("&cНет рецепта под эти ингредиенты. Список: &e/brewcraft recipes"));
            return;
        }

        // списываем ингредиенты
        Map<String, Integer> need = new HashMap<>();
        for (Map.Entry<String, Integer> en : found.barrel().ingredients().entrySet()) {
            need.put(en.getKey(), en.getValue() * batches);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s == null || s.getType().isAir()) continue;
            String key = plugin.items().keyOf(s);
            int rem = need.getOrDefault(key, 0);
            if (rem <= 0) continue;
            int take = Math.min(rem, s.getAmount());
            need.put(key, rem - take);
            if (take >= s.getAmount()) {
                inv.setItem(i, null);
            } else {
                ItemStack c = s.clone();
                c.setAmount(s.getAmount() - take);
                inv.setItem(i, c);
            }
        }

        int count = batches * found.barrel().yield();
        long dur = (long) (found.barrel().minutes() * 60_000L / timeScale());
        pdc.set(Keys.B_STATE, STR, "F");
        pdc.set(Keys.B_START, LONG, now);
        pdc.set(Keys.B_DUR, LONG, dur);
        pdc.set(Keys.B_RESULT, STR, found.id());
        pdc.set(Keys.B_COUNT, INT, count);
        st.update(true);

        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_BARREL_CLOSE, 1f, 0.8f);
        p.sendActionBar(ItemFactory.text("&aБрожение запущено: " + found.name() + " &7×" + count
                + " &7— готово через &e" + fmt(dur)));
    }

    private void clearBarrel(PersistentDataContainer pdc) {
        pdc.remove(Keys.B_STATE);
        pdc.remove(Keys.B_START);
        pdc.remove(Keys.B_DUR);
        pdc.remove(Keys.B_RESULT);
        pdc.remove(Keys.B_COUNT);
    }

    // ------------------------------------------------------------------ АППАРАТ

    /** Источник тепла под аппаратом: во сколько раз меняется время перегонки и какая доля продукта получается. */
    private record Heat(double time, double yield, String label) {}

    /** Параметры нагрева или null, если аппарат стоит не на огне. Настраивается в config.yml (still.heat). */
    private Heat heat(Block still) {
        Block below = still.getRelative(BlockFace.DOWN);
        Material m = below.getType();
        String key;
        double defTime, defYield;
        String label;
        if (m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE) {
            if (!(below.getBlockData() instanceof Lightable l && l.isLit())) return null;
            boolean soul = m == Material.SOUL_CAMPFIRE;
            key = soul ? "soul_campfire" : "campfire";
            defTime = soul ? 0.7 : 1.0;
            defYield = 1.0;
            label = soul ? "костёр душ" : "костёр";
        } else if (m == Material.MAGMA_BLOCK) {
            key = "magma_block"; defTime = 0.6; defYield = 0.85; label = "магма";
        } else if (m == Material.LAVA) {
            key = "lava"; defTime = 0.5; defYield = 0.8; label = "лава";
        } else {
            return null;
        }
        var cfg = plugin.getConfig();
        return new Heat(Math.max(0.05, cfg.getDouble("still.heat." + key + ".time", defTime)),
                Math.max(0.05, Math.min(1.0, cfg.getDouble("still.heat." + key + ".yield", defYield))), label);
    }

    private void still(PlayerInteractEvent e, Block b, Player p, ItemStack inHand) {
        e.setCancelled(true); // не открываем ванильную печь
        Furnace st = (Furnace) b.getState();
        PersistentDataContainer pdc = st.getPersistentDataContainer();
        long now = System.currentTimeMillis();

        // --- аппарат работает / готово ---
        if (pdc.has(Keys.S_STATE, STR)) {
            long start = pdc.getOrDefault(Keys.S_START, LONG, now);
            long end = pdc.getOrDefault(Keys.S_END, LONG, now);
            Drink out = plugin.drinks().get(pdc.get(Keys.S_RESULT, STR));
            int count = pdc.getOrDefault(Keys.S_COUNT, INT, 0);
            if (out == null) {
                clearStill(pdc);
                st.update(true);
                return;
            }
            if (now < end) {
                int pct = (int) Math.min(100, (now - start) * 100 / Math.max(1, end - start));
                p.sendActionBar(ItemFactory.text("&6Перегонка: &e" + pct + "% &7— осталось &e" + fmt(end - now)));
                return;
            }
            ItemFactory.give(p, plugin.items().drink(out, 1, 1), count);
            clearStill(pdc);
            st.update(true);
            p.sendActionBar(ItemFactory.text("&aВы собрали: " + out.name() + " &7×" + count));
            b.getWorld().playSound(b.getLocation(), Sound.ITEM_BOTTLE_FILL, 1f, 1f);
            return;
        }

        // --- пусто: ждём бутылку в руке ---
        String did = plugin.items().drinkId(inHand);
        Drink in = plugin.drinks().get(did);
        if (in == null || in.distill() == null) {
            p.sendActionBar(ItemFactory.text("&7Возьмите в руку бутылку браги или напитка для перегонки"));
            return;
        }
        Drink out = plugin.drinks().get(in.distill().result());
        if (out == null) {
            p.sendActionBar(ItemFactory.text("&cОшибка конфига: нет напитка " + in.distill().result()));
            return;
        }
        Heat heat = heat(b);
        if (heat == null) {
            p.sendActionBar(ItemFactory.text("&cАппарат нужно поставить на горящий костёр (или лаву/магму)"));
            return;
        }

        int cap = Math.max(1, plugin.getConfig().getInt("still.capacity", 16));
        int amount = Math.min(inHand.getAmount(), cap);
        int outCount = Math.max(1, (int) Math.floor(amount * in.distill().ratio() * heat.yield()));
        long dur = (long) (amount * in.distill().secondsPerBottle() * 1000L / timeScale() * heat.time());

        pdc.set(Keys.S_STATE, STR, "R");
        pdc.set(Keys.S_START, LONG, now);
        pdc.set(Keys.S_END, LONG, now + dur);
        pdc.set(Keys.S_RESULT, STR, out.id());
        pdc.set(Keys.S_COUNT, INT, outCount);
        st.update(true);

        if (p.getGameMode() != GameMode.CREATIVE) {
            p.getInventory().getItemInMainHand().subtract(amount);
            ItemFactory.give(p, new ItemStack(Material.GLASS_BOTTLE), amount);
        }
        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 1f, 1f);
        p.sendActionBar(ItemFactory.text("&aПерегонка запущена (" + heat.label() + "): " + out.name() + " &7×" + outCount
                + " &7— готово через &e" + fmt(dur)));
    }

    private void clearStill(PersistentDataContainer pdc) {
        pdc.remove(Keys.S_STATE);
        pdc.remove(Keys.S_START);
        pdc.remove(Keys.S_END);
        pdc.remove(Keys.S_RESULT);
        pdc.remove(Keys.S_COUNT);
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s >= 60 ? (s / 60) + " мин " : "") + (s % 60) + " с";
    }
}
