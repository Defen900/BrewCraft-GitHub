package dev.brewcraft;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Посадка, сбор и ломание новых растений: виноград и хмель. */
public final class CropListener implements Listener {

    /** Описание культуры. Реальный блок — ванильный (растёт сам и от костной муки), метка — в чанке. */
    private record Crop(String id, Material material, String seedId, String produceId,
                        boolean perennial, int ripeAge, Set<Material> soils) {}

    private final BrewCraft plugin;
    private final CropStore store;
    private final Map<String, Crop> byId = new HashMap<>();
    private final Map<String, Crop> bySeed = new HashMap<>();

    public CropListener(BrewCraft plugin) {
        this.plugin = plugin;
        this.store = plugin.crops();

        Set<Material> vineSoil = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT, Material.PODZOL,
                Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.FARMLAND, Material.MOSS_BLOCK);
        // Виноград: куст-лоза, многолетний (после сбора возвращается в стадию 1 и растёт заново)
        add(new Crop("grape", Material.SWEET_BERRY_BUSH, "grape_seeds", "grapes", true, 2, vineSoil));
        // Хмель: однолетний, сажать на грядку
        add(new Crop("hop", Material.BEETROOTS, "hop_seeds", "hops", false, 3, EnumSet.of(Material.FARMLAND)));
    }

    private void add(Crop c) {
        byId.put(c.id(), c);
        bySeed.put(c.seedId(), c);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = e.getClickedBlock();
        if (clicked == null) return;
        Player p = e.getPlayer();
        ItemStack hand = e.getItem();

        // ---- посадка ----
        String seedId = plugin.items().customId(hand);
        Crop seedCrop = seedId == null ? null : bySeed.get(seedId);
        if (seedCrop != null) {
            // наши семена никогда не должны посадить ванильную пшеницу/свёклу
            e.setUseItemInHand(Event.Result.DENY);
            if (e.useInteractedBlock() == Event.Result.DENY) return;
            if (clicked.getType().isInteractable() && !p.isSneaking()) return;
            if (e.getBlockFace() != BlockFace.UP) return;
            if (!seedCrop.soils().contains(clicked.getType())) {
                p.sendActionBar(ItemFactory.text("&cСюда это не посадить"));
                return;
            }
            Block target = clicked.getRelative(BlockFace.UP);
            if (!target.getType().isAir()) return;
            target.setType(seedCrop.material(), false);
            store.set(target, seedCrop.id());
            target.getWorld().playSound(target.getLocation(), Sound.ITEM_CROP_PLANT, 1f, 1f);
            if (p.getGameMode() != GameMode.CREATIVE) p.getInventory().getItemInMainHand().subtract();
            return;
        }

        // ---- сбор спелого винограда ПКМ ----
        String mark = store.get(clicked);
        if (mark == null) return;
        Crop c = byId.get(mark);
        if (c == null || clicked.getType() != c.material() || !c.perennial()) return;
        if (hand != null && hand.getType() == Material.BONE_MEAL) return;
        if (e.useInteractedBlock() == Event.Result.DENY) return;

        BlockData bd = clicked.getBlockData();
        if (bd instanceof Ageable age && age.getAge() >= c.ripeAge()) {
            e.setCancelled(true);
            int amount = 1 + ThreadLocalRandom.current().nextInt(age.getAge() == age.getMaximumAge() ? 3 : 2);
            drop(clicked, plugin.items().custom(c.produceId(), amount));
            age.setAge(1);
            clicked.setBlockData(age, false);
            clicked.getWorld().playSound(clicked.getLocation(), Sound.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 1f, 1f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        String mark = store.get(b);
        if (mark == null) return;
        store.remove(b);
        Crop c = byId.get(mark);
        if (c == null || b.getType() != c.material()) return;

        e.setDropItems(false); // убираем ванильные ягоды/свёклу
        if (e.getPlayer().getGameMode() == GameMode.CREATIVE) return;

        boolean ripe = b.getBlockData() instanceof Ageable a && a.getAge() >= c.ripeAge();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        drop(b, plugin.items().custom(c.seedId(), 1 + (ripe && r.nextBoolean() ? 1 : 0)));
        if (ripe) drop(b, plugin.items().custom(c.produceId(), 1 + r.nextInt(3)));
    }

    private void drop(Block b, ItemStack stack) {
        if (stack == null) return;
        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().dropItemNaturally(loc, stack);
    }
}
