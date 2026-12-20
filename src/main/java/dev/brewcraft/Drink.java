package dev.brewcraft;

import org.bukkit.potion.PotionEffectType;

import java.util.List;
import java.util.Map;

/** Описание напитка из drinks.yml. */
public record Drink(
        String id,
        String name,
        String model,
        double abv,
        boolean drinkable,
        List<String> lore,
        List<EffectDef> effects,
        BarrelRecipe barrel,
        Distill distill,
        double sober,
        boolean cure) {

    /** Алкогольный напиток (учитывается в журнале дегустаций и вызывает опьянение). */
    public boolean alcoholic() {
        return drinkable && sober <= 0 && abv > 0;
    }

    public record EffectDef(PotionEffectType type, int ticks, int amplifier) {}

    /** Рецепт для бродильной бочки (брожение или выдержка). */
    public record BarrelRecipe(Map<String, Integer> ingredients, int minutes, int yield,
                               int agingStepMinutes, int maxStars) {}

    /** Перегонка в аппарате. */
    public record Distill(String result, int secondsPerBottle, double ratio) {}
}
