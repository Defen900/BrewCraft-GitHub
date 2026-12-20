package dev.brewcraft;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Посадка, сбор и ломание винограда и хмеля. Сами растения — сущности (см. {@link PlantManager}),
 * поэтому кликать по ним приходится как по сущностям, а не как по блокам.
 */
public final class CropListener implements Listener {
    private final BrewCraft plugin;
    private final PlantManager plants;

    public CropListener(BrewCraft plugin) {
        this.plugin = plugin;
        this.plants = plugin.plants();
    }

    /** Выполнить действие в потоке региона сущности (требование Folia). */
    private void onOwner(Entity en, Runnable action) {
        if (plugin.getServer().isOwnedByCurrentRegion(en)) action.run();
        else en.getScheduler().run(plugin, task -> action.run(), null);
    }

    // ---------------------------------------------------------------- посадка

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = e.getClickedBlock();
        if (clicked == null) return;
        Player p = e.getPlayer();
        ItemStack hand = e.getItem();

        String seedId = plugin.items().customId(hand);
        PlantManager.Type t = plants.bySeed(seedId);
        if (t == null) return;

        // наши семена никогда не должны посадить ванильную пшеницу/свёклу
        e.setUseItemInHand(Event.Result.DENY);
        if (e.useInteractedBlock() == Event.Result.DENY) return;
        if (clicked.getType().isInteractable() && !p.isSneaking()) return;
        if (e.getBlockFace() != BlockFace.UP) return;
        if (!t.soils().contains(clicked.getType())) {
            p.sendActionBar(ItemFactory.text("&cСюда это не посадить"));
            return;
        }
        Block target = clicked.getRelative(BlockFace.UP);
        if (!target.getType().isAir()) return;
        if (plants.find(target) != null) return;

        plants.spawn(target, t, 0);
        target.getWorld().playSound(target.getLocation(), Sound.ITEM_CROP_PLANT, 1f, 1f);
        if (p.getGameMode() != GameMode.CREATIVE) p.getInventory().getItemInMainHand().subtract();
    }

    // ---------------------------------------------------------------- ПКМ по растению

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!(e.getRightClicked() instanceof Interaction hit)) return;
        PlantManager.Type t = plants.typeOf(hit);
        if (t == null) return;
        e.setCancelled(true);

        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean creative = p.getGameMode() == GameMode.CREATIVE;

        if (hand.getType() == Material.BONE_MEAL) {
            if (plants.stage(hit) < PlantManager.MAX_STAGE) {
                if (!creative) hand.subtract();
                onOwner(hit, () -> plants.bonemeal(hit));
            }
            return;
        }
        // спелый виноград собирается ПКМ (хмель — только ломанием, как свёкла)
        if (t.perennial()) onOwner(hit, () -> plants.harvest(hit));
    }

    // ---------------------------------------------------------------- удар по растению (ломание)

    // Удар по Interaction-сущности в разных версиях приходит то как PrePlayerAttackEntityEvent,
    // то как EntityDamageByEntityEvent — слушаем оба, повторное срабатывание безвредно.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        if (e.getAttacked() instanceof Interaction hit && plants.typeOf(hit) != null) {
            e.setCancelled(true);
            punch(e.getPlayer(), hit);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Interaction hit && e.getDamager() instanceof Player p
                && plants.typeOf(hit) != null) {
            e.setCancelled(true);
            punch(p, hit);
        }
    }

    private void punch(Player p, Interaction hit) {
        boolean creative = p.getGameMode() == GameMode.CREATIVE;
        onOwner(hit, () -> {
            if (hit.isValid()) plants.breakByPlayer(hit, creative);
        });
    }

    // ---------------------------------------------------------------- блоки рядом с растением

    /** Сломали землю под растением — оно падает сразу, не ждёт проверки. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Interaction hit = plants.find(e.getBlock().getRelative(BlockFace.UP));
        if (hit == null) return;
        plants.uproot(hit, e.getPlayer().getGameMode() != GameMode.CREATIVE);
    }

    /** Как и у ванильных посевов, в клетку с растением ничего поставить нельзя. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (plants.find(e.getBlockPlaced()) != null) e.setCancelled(true);
    }
}
