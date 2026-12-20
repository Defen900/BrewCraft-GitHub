package dev.brewcraft;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class BrewCraft extends JavaPlugin {
    private DrinkRegistry drinks;
    private ItemFactory items;
    private CropStore crops;
    private PlantManager plants;
    private BlockVisuals visuals;
    private DrunkManager drunk;
    private WildPlants wild;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "drinks.yml").exists()) saveResource("drinks.yml", false);

        Keys.init(this);
        crops = new CropStore();
        plants = new PlantManager(this);
        drinks = new DrinkRegistry(this);
        items = new ItemFactory(this);
        visuals = new BlockVisuals(this);
        drunk = new DrunkManager(this);
        drinks.load();

        var pm = getServer().getPluginManager();
        pm.registerEvents(plants, this);
        pm.registerEvents(new CropListener(this), this);
        pm.registerEvents(new MachineListener(this), this);
        pm.registerEvents(new DrinkListener(this), this);
        pm.registerEvents(new ToastListener(this), this);
        pm.registerEvents(visuals, this);
        pm.registerEvents(drunk, this);
        wild = new WildPlants(this);
        pm.registerEvents(wild, this);

        var cmd = new BrewCommand(this);
        getCommand("brewcraft").setExecutor(cmd);
        getCommand("brewcraft").setTabCompleter(cmd);

        registerRecipes();
        getLogger().info("BrewCraft включён (Folia-совместим).");
    }

    private void registerRecipes() {
        // --- семена: стартовые рецепты из ванильных вещей ---
        ShapelessRecipe grapeStart = new ShapelessRecipe(new NamespacedKey(this, "grape_seeds_start"),
                items.custom("grape_seeds", 1));
        grapeStart.addIngredient(Material.SWEET_BERRIES);
        grapeStart.addIngredient(Material.WHEAT_SEEDS);
        getServer().addRecipe(grapeStart);

        ShapelessRecipe hopStart = new ShapelessRecipe(new NamespacedKey(this, "hop_seeds_start"),
                items.custom("hop_seeds", 1));
        hopStart.addIngredient(Material.BEETROOT_SEEDS);
        hopStart.addIngredient(Material.VINE);
        getServer().addRecipe(hopStart);

        // --- из собранного урожая можно получить 2 семени ---
        ShapelessRecipe grapeMore = new ShapelessRecipe(new NamespacedKey(this, "grape_seeds_from_grapes"),
                items.custom("grape_seeds", 2));
        grapeMore.addIngredient(new RecipeChoice.ExactChoice(items.custom("grapes", 1)));
        getServer().addRecipe(grapeMore);

        ShapelessRecipe hopMore = new ShapelessRecipe(new NamespacedKey(this, "hop_seeds_from_hops"),
                items.custom("hop_seeds", 2));
        hopMore.addIngredient(new RecipeChoice.ExactChoice(items.custom("hops", 1)));
        getServer().addRecipe(hopMore);

        // --- бродильная бочка: бочка + 4 железа ---
        ShapedRecipe barrel = new ShapedRecipe(new NamespacedKey(this, "ferment_barrel"), items.custom("barrel", 1));
        barrel.shape(" I ", "IBI", " I ");
        barrel.setIngredient('I', Material.IRON_INGOT);
        barrel.setIngredient('B', Material.BARREL);
        getServer().addRecipe(barrel);

        // --- самогонный аппарат: 7 меди + котёл + печь ---
        ShapedRecipe still = new ShapedRecipe(new NamespacedKey(this, "still"), items.custom("still", 1));
        still.shape("CCC", "CKC", "CFC");
        still.setIngredient('C', Material.COPPER_INGOT);
        still.setIngredient('K', Material.CAULDRON);
        still.setIngredient('F', Material.FURNACE);
        getServer().addRecipe(still);
    }

    public DrinkRegistry drinks() { return drinks; }
    public ItemFactory items() { return items; }
    public CropStore crops() { return crops; }
    public PlantManager plants() { return plants; }
    public BlockVisuals visuals() { return visuals; }
    public DrunkManager drunk() { return drunk; }
    public WildPlants wild() { return wild; }
}
