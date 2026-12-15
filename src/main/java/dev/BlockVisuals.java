package dev.brewcraft;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Уникальный внешний вид бочки и аппарата: поверх ванильного блока ставится ItemDisplay
 * с моделью из ресурспака. Без ресурспака игрок просто видит обычный бочонок/печь.
 */
public final class BlockVisuals implements Listener {
    private final BrewCraft plugin;

    public BlockVisuals(BrewCraft plugin) {
        this.plugin = plugin;
    }

    public void spawn(Block b, String type) {
        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(plugin.items().custom(type, 1));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(1.002f, 1.002f, 1.002f), new AxisAngle4f()));
            d.setPersistent(true);
            d.getPersistentDataContainer().set(Keys.VISUAL, PersistentDataType.STRING, type);
        });
    }

    public void remove(Block b) {
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        for (Entity en : b.getChunk().getEntities()) {
            if (en instanceof ItemDisplay
                    && en.getPersistentDataContainer().has(Keys.VISUAL, PersistentDataType.STRING)
                    && en.getLocation().distanceSquared(c) < 0.04) {
                en.remove();
            }
        }
    }

    /** Тип машины на блоке (barrel / still) или null. */
    public static String machineType(Block b) {
        switch (b.getType()) {
            case BARREL, FURNACE -> {
                BlockState st = b.getState(false);
                if (st instanceof TileState ts) {
                    return ts.getPersistentDataContainer().get(Keys.BLOCK, PersistentDataType.STRING);
                }
            }
            default -> {}
        }
        return null;
    }

    /** Чистим "осиротевшие" модели (блок убрали командой, WorldEdit и т.п.). */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        Chunk chunk = e.getChunk();
        boolean has = false;
        for (Entity en : e.getEntities()) {
            if (en instanceof ItemDisplay && en.getPersistentDataContainer().has(Keys.VISUAL, PersistentDataType.STRING)) {
                has = true;
                break;
            }
        }
        if (!has) return;
        // проверку блоков делаем уже в потоке региона чанка
        plugin.getServer().getRegionScheduler().run(plugin, chunk.getWorld(), chunk.getX(), chunk.getZ(), task -> {
            List<Entity> dead = new ArrayList<>();
            for (Entity en : chunk.getEntities()) {
                if (!(en instanceof ItemDisplay)) continue;
                String type = en.getPersistentDataContainer().get(Keys.VISUAL, PersistentDataType.STRING);
                if (type == null) continue;
                Block b = en.getLocation().getBlock();
                if (!type.equals(machineType(b))) dead.add(en);
            }
            dead.forEach(Entity::remove);
        });
    }
}
