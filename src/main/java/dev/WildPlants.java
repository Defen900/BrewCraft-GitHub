package dev.brewcraft;

import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Дикие заросли винограда и хмеля в новых чанках.
 * Работает через RegionScheduler чанка, поэтому безопасно для Folia.
 * Растения не выходят за границы своего чанка, чтобы не трогать соседние регионы.
 */
public final class WildPlants implements Listener {
    private final BrewCraft plugin;

    public WildPlants(BrewCraft plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        if (!e.isNewChunk()) return;
        if (!plugin.getConfig().getBoolean("wild-plants.enabled", true)) return;
        World w = e.getWorld();
        if (w.getEnvironment() != World.Environment.NORMAL) return;
        int cx = e.getChunk().getX(), cz = e.getChunk().getZ();
        plugin.getServer().getRegionScheduler().run(plugin, w, cx, cz, task -> populate(w, cx, cz, 1.0));
    }

    /** boost умножает шансы (используется командой /bc wild). */
    public void populate(World w, int cx, int cz, double boost) {
        if (!w.isChunkLoaded(cx, cz)) return;
        var cfg = plugin.getConfig();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (r.nextDouble() < cfg.getDouble("wild-plants.grape-chance", 0.1) * boost) {
            patch(w, cx, cz, true, biomes("wild-plants.grape-biomes"));
        }
        if (r.nextDouble() < cfg.getDouble("wild-plants.hop-chance", 0.1) * boost) {
            patch(w, cx, cz, false, biomes("wild-plants.hop-biomes"));
        }
    }

    private Set<String> biomes(String path) {
        List<String> l = plugin.getConfig().getStringList(path);
        Set<String> s = new HashSet<>();
        for (String b : l) s.add(b.toLowerCase());
        return s;
    }

    private void patch(World w, int cx, int cz, boolean grape, Set<String> biomes) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int minX = cx * 16, minZ = cz * 16;
        int centerX = minX + 2 + r.nextInt(12);
        int centerZ = minZ + 2 + r.nextInt(12);
        int attempts = 3 + r.nextInt(4);
        for (int i = 0; i < attempts; i++) {
            int x = Math.max(minX, Math.min(minX + 15, centerX + r.nextInt(5) - 2));
            int z = Math.max(minZ, Math.min(minZ + 15, centerZ + r.nextInt(5) - 2));
            int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            Block ground = w.getBlockAt(x, y, z);
            if (ground.getType() != Material.GRASS_BLOCK) continue;
            if (!biomes.isEmpty() && !biomes.contains(ground.getBiome().key().value())) continue;
            Block above = ground.getRelative(0, 1, 0);
            if (!above.getType().isAir()) continue;

            if (grape) {
                above.setType(Material.SWEET_BERRY_BUSH, false);
                setAge(above, r.nextInt(4));
                plugin.crops().set(above, "grape");
            } else {
                ground.setType(Material.FARMLAND, false);
                above.setType(Material.BEETROOTS, false);
                setAge(above, 1 + r.nextInt(3));
                plugin.crops().set(above, "hop");
            }
        }
    }

    private void setAge(Block b, int age) {
        if (b.getBlockData() instanceof Ageable a) {
            a.setAge(Math.min(age, a.getMaximumAge()));
            b.setBlockData(a, false);
        }
    }
}
