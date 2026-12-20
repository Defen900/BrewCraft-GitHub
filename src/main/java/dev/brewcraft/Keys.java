package dev.brewcraft;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Все NamespacedKey плагина в одном месте. */
public final class Keys {
    private Keys() {}

    public static NamespacedKey ITEM;      // id кастомного предмета (grapes, barrel, ...)
    public static NamespacedKey DRINK;     // id напитка на бутылке
    public static NamespacedKey STARS;     // качество бутылки 1..5
    public static NamespacedKey BLOCK;     // тип машины на блоке: barrel / still
    public static NamespacedKey CROPS;     // метки растений в чанке
    public static NamespacedKey DRUNK;     // уровень опьянения игрока
    public static NamespacedKey TOLERANCE; // толерантность игрока к алкоголю
    public static NamespacedKey TASTED;    // журнал дегустаций: id попробованных напитков через запятую
    public static NamespacedKey VISUAL;    // метка ItemDisplay-модели машины
    public static NamespacedKey PLANT;     // id культуры на Interaction-хитбоксе растения (grape / hop)
    public static NamespacedKey P_STAGE;   // стадия роста растения 0..3
    public static NamespacedKey P_START;   // время (мс) начала текущей стадии
    public static NamespacedKey P_VIS;     // метка ItemDisplay-модели растения

    // состояние бочки
    public static NamespacedKey B_STATE, B_START, B_DUR, B_RESULT, B_COUNT;
    // состояние аппарата
    public static NamespacedKey S_STATE, S_START, S_END, S_RESULT, S_COUNT;

    public static void init(Plugin p) {
        ITEM = new NamespacedKey(p, "item");
        DRINK = new NamespacedKey(p, "drink");
        STARS = new NamespacedKey(p, "stars");
        BLOCK = new NamespacedKey(p, "block");
        CROPS = new NamespacedKey(p, "crops");
        DRUNK = new NamespacedKey(p, "drunk");
        TOLERANCE = new NamespacedKey(p, "tolerance");
        TASTED = new NamespacedKey(p, "tasted");
        VISUAL = new NamespacedKey(p, "visual");
        PLANT = new NamespacedKey(p, "plant");
        P_STAGE = new NamespacedKey(p, "p_stage");
        P_START = new NamespacedKey(p, "p_start");
        P_VIS = new NamespacedKey(p, "p_vis");
        B_STATE = new NamespacedKey(p, "b_state");
        B_START = new NamespacedKey(p, "b_start");
        B_DUR = new NamespacedKey(p, "b_dur");
        B_RESULT = new NamespacedKey(p, "b_result");
        B_COUNT = new NamespacedKey(p, "b_count");
        S_STATE = new NamespacedKey(p, "s_state");
        S_START = new NamespacedKey(p, "s_start");
        S_END = new NamespacedKey(p, "s_end");
        S_RESULT = new NamespacedKey(p, "s_result");
        S_COUNT = new NamespacedKey(p, "s_count");
    }
}
