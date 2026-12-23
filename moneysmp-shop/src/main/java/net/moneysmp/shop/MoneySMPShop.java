package net.moneysmp.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class MoneySMPShop extends JavaPlugin implements Listener {
    private Economy economy;
    private final Map<UUID, View> views = new HashMap<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp != null) economy = rsp.getProvider();
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("shop")).setExecutor((sender, command, label, args) -> {
            if (sender instanceof Player p) openMain(p);
            return true;
        });
        getLogger().info("MoneySMPShop enabled. Vault economy: " + (economy != null));
    }

    private void openMain(Player p) {
        ConfigurationSection menu = getConfig().getConfigurationSection("menu");
        int size = menu == null ? 27 : menu.getInt("size", 27);
        String title = menu == null ? "SHOP" : menu.getString("title", "SHOP");
        Inventory inv = Bukkit.createInventory(new ShopHolder(), size, color(title));
        fillBackground(inv, menu == null ? null : menu.getConfigurationSection("background"));
        ConfigurationSection cats = menu == null ? null : menu.getConfigurationSection("categories");
        if (cats != null) for (String key : cats.getKeys(false)) {
            ConfigurationSection c = cats.getConfigurationSection(key);
            if (c == null) continue;
            int slot = c.getInt("slot", -1);
            if (slot >= 0 && slot < size) inv.setItem(slot, item(c.getString("material", "STONE"), c.getString("title", key), List.of()));
        }
        views.put(p.getUniqueId(), new View("", 0, true));
        p.openInventory(inv);
    }

    private void openCategory(Player p, String category, int page) {
        ConfigurationSection c = getConfig().getConfigurationSection("categories." + category);
        if (c == null) return;
        int size = c.getInt("size", 27);
        Inventory inv = Bukkit.createInventory(new ShopHolder(), size, color(c.getString("title", "SHOP » " + category.toUpperCase(Locale.ROOT))));
        fillBackground(inv, getConfig().getConfigurationSection("menu.background"));
        ConfigurationSection products = c.getConfigurationSection("items");
        List<String> keys = products == null ? List.of() : new ArrayList<>(products.getKeys(false));
        keys.sort(Comparator.comparingInt(k -> products.getInt(k + ".slot", 999)));
        // Items are paged in stable groups of 18; page controls are configurable and are not
        // assigned invented positions when the reference image does not show them.
        int perPage = 18;
        int start = page * perPage;
        for (int i = start; i < Math.min(start + perPage, keys.size()); i++) {
            String key = keys.get(i);
            ConfigurationSection product = products.getConfigurationSection(key);
            if (product == null) continue;
            int slot = product.getInt("slot", -1);
            if (slot >= 0 && slot < size) {
                List<String> lore = new ArrayList<>();
                lore.add(color("&7Description:"));
                String desc = product.getString("description", "");
                if (!desc.isBlank()) lore.add(color("&7" + desc));
                lore.add("");
                lore.add(color("&fPrice: &a$" + format(product.getDouble("price", 0))));
                lore.add("");
                lore.add(color("&f➜ &nCLICK&f to purchase"));
                inv.setItem(slot, item(product.getString("material", "STONE"), product.getString("name", key), lore));
            }
        }
        ConfigurationSection pg = c.getConfigurationSection("pagination");
        if (pg != null) {
            int prev = pg.getInt("previous-slot", -1), next = pg.getInt("next-slot", -1);
            if (page > 0 && prev >= 0 && prev < size) inv.setItem(prev, item(pg.getString("previous-material", "ARROW"), pg.getString("previous-name", "Previous Page"), List.of()));
            if (start + perPage < keys.size() && next >= 0 && next < size) inv.setItem(next, item(pg.getString("next-material", "ARROW"), pg.getString("next-name", "Next Page"), List.of()));
        }
        views.put(p.getUniqueId(), new View(category, page, false));
        p.openInventory(inv);
    }

    private void fillBackground(Inventory inv, ConfigurationSection bg) {
        if (bg == null || !bg.getBoolean("enabled", true)) return;
        ItemStack pane = item(bg.getString("material", "BLACK_STAINED_GLASS_PANE"), bg.getString("name", " "), List.of());
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
    }

    private ItemStack item(String materialName, String name, List<String> lore) {
        Material material = Material.matchMaterial(materialName == null ? "STONE" : materialName);
        ItemStack stack = new ItemStack(material == null ? Material.STONE : material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            if (!lore.isEmpty()) meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !(e.getInventory().getHolder() instanceof ShopHolder)) return;
        e.setCancelled(true);
        if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) return;
        View view = views.get(p.getUniqueId());
        if (view == null) return;
        if (view.main) {
            ConfigurationSection cats = getConfig().getConfigurationSection("menu.categories");
            if (cats != null) for (String key : cats.getKeys(false)) {
                ConfigurationSection c = cats.getConfigurationSection(key);
                if (c != null && c.getInt("slot", -1) == e.getRawSlot()) { openCategory(p, key, 0); return; }
            }
            return;
        }
        ConfigurationSection c = getConfig().getConfigurationSection("categories." + view.category);
        if (c == null) return;
        ConfigurationSection pg = c.getConfigurationSection("pagination");
        if (pg != null && e.getRawSlot() == pg.getInt("previous-slot", -1) && view.page > 0) { openCategory(p, view.category, view.page - 1); return; }
        if (pg != null && e.getRawSlot() == pg.getInt("next-slot", -1)) { openCategory(p, view.category, view.page + 1); return; }
        ConfigurationSection products = c.getConfigurationSection("items");
        if (products == null) return;
        for (String key : products.getKeys(false)) {
            ConfigurationSection product = products.getConfigurationSection(key);
            if (product == null || product.getInt("slot", -1) != e.getRawSlot()) continue;
            double price = product.getDouble("price", 0);
            int amount = Math.max(1, product.getInt("amount", 1));
            Material mat = Material.matchMaterial(product.getString("material", "STONE"));
            if (mat == null || price < 0) return;
            if (economy == null) { p.sendMessage(color("&cShop economy unavailable: install Vault and an economy provider.")); return; }
            if (economy.getBalance(p) < price) { p.sendMessage(color("&cYou don't have enough money.")); return; }
            if (!p.getInventory().addItem(new ItemStack(mat, amount)).isEmpty()) { p.sendMessage(color("&cYour inventory is full.")); return; }
            economy.withdrawPlayer(p, price);
            p.sendMessage(color("&aPurchased " + amount + "x " + product.getString("name", key) + " for $" + format(price) + "."));
            return;
        }
    }

    private String format(double n) { return n == Math.rint(n) ? String.format(Locale.US, "%.0f", n) : String.format(Locale.US, "%.2f", n); }
    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s); }
    private static final class ShopHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    private record View(String category, int page, boolean main) {}
}
