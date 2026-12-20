package dev.brewcraft;

import org.bukkit.Chunk;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * УСТАРЕЛО: раньше растения были ванильными блоками (куст ягод / свёкла) с меткой в чанке.
 * Теперь растения — сущности (см. PlantManager); класс нужен только для переноса старых посадок.
 * Метки "это наше растение" хранятся в PersistentDataContainer чанка,
 * формат: "x,y,z=cropId;x,y,z=cropId".
 * Вызывать нужно из потока региона, которому принадлежит блок (в событиях это так).
 */
public final class CropStore {

    private static String pos(Block b) {
        return b.getX() + "," + b.getY() + "," + b.getZ();
    }

    public String get(Block b) {
        PersistentDataContainer pdc = b.getChunk().getPersistentDataContainer();
        String raw = pdc.get(Keys.CROPS, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return null;
        String prefix = pos(b) + "=";
        for (String e : raw.split(";")) {
            if (e.startsWith(prefix)) return e.substring(prefix.length());
        }
        return null;
    }

    public void set(Block b, String cropId) {
        List<String> entries = read(b);
        String prefix = pos(b) + "=";
        entries.removeIf(e -> e.startsWith(prefix));
        entries.add(prefix + cropId);
        write(b, entries);
    }

    public void remove(Block b) {
        List<String> entries = read(b);
        String prefix = pos(b) + "=";
        if (entries.removeIf(e -> e.startsWith(prefix))) write(b, entries);
    }

    private List<String> read(Block b) {
        String raw = b.getChunk().getPersistentDataContainer().get(Keys.CROPS, PersistentDataType.STRING);
        List<String> list = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String e : raw.split(";")) if (!e.isEmpty()) list.add(e);
        }
        return list;
    }

    private void write(Block b, List<String> entries) {
        PersistentDataContainer pdc = b.getChunk().getPersistentDataContainer();
        if (entries.isEmpty()) pdc.remove(Keys.CROPS);
        else pdc.set(Keys.CROPS, PersistentDataType.STRING, String.join(";", entries));
    }

    /** Забрать и стереть все старые метки чанка (для миграции в PlantManager). */
    public List<String> drain(Chunk c) {
        PersistentDataContainer pdc = c.getPersistentDataContainer();
        String raw = pdc.get(Keys.CROPS, PersistentDataType.STRING);
        List<String> list = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String e : raw.split(";")) if (!e.isEmpty()) list.add(e);
        }
        pdc.remove(Keys.CROPS);
        return list;
    }
}
