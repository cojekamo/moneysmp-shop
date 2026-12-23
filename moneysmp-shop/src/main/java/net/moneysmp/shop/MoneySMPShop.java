package net.moneysmp.shop;

import com.google.common.collect.LinkedHashMultimap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class MoneySMPShop extends JavaPlugin implements Listener {
    private static final int[] ITEM_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

    @Override public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("shop")).setExecutor((sender, command, label, args) -> {
            if (sender instanceof Player p) openMain(p);
            else sender.sendMessage("Only players can use /shop.");
            return true;
        });
    }

    @Override public void onDisable() {
        // Without our listener the menu items could be taken, so close every open shop.
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof ShopHolder) p.closeInventory();
        }
    }

    private void openMain(Player p) {
        ConfigurationSection menu = getConfig().getConfigurationSection("menu");
        if (menu == null) { p.sendMessage(text("&cThe shop is not configured.")); return; }
        ShopHolder holder = new ShopHolder();
        Inventory inv = create(holder, menu.getInt("size", 27), menu.getString("title", "SHOP"));
        ConfigurationSection categories = menu.getConfigurationSection("categories");
        if (categories != null) for (String key : categories.getKeys(false)) {
            ConfigurationSection c = categories.getConfigurationSection(key);
            if (c == null) continue;
            List<String> lore = new ArrayList<>();
            lore.add("&8Description:");
            lore.add("");
            for (String line : c.getStringList("description")) lore.add("&f" + line);
            lore.add("");
            lore.add("&f↪ &l&nCLICK&f to browse");
            place(inv, holder, c.getInt("slot", -1), c.getString("material"), c.getString("title", key), lore,
                    () -> openCategory(p, key, 0));
        }
        fillEmpty(inv);
        p.openInventory(inv);
    }

    private void openCategory(Player p, String category, int page) {
        ConfigurationSection c = getConfig().getConfigurationSection("categories." + category);
        if (c == null) return; // category not filled in yet
        ShopHolder holder = new ShopHolder();
        Inventory inv = create(holder, c.getInt("size", 36), c.getString("title", category));
        // Items fill only the middle of the menu, in the order they appear in config.yml.
        ConfigurationSection items = c.getConfigurationSection("items");
        List<String> keys = items == null ? List.of() : new ArrayList<>(items.getKeys(false));
        int start = page * ITEM_SLOTS.length;
        boolean hasNext = keys.size() > start + ITEM_SLOTS.length;
        for (int i = start; i < Math.min(start + ITEM_SLOTS.length, keys.size()); i++) {
            String materialName = keys.get(i);
            double price = items.getDouble(materialName, 0);
            String name = smallCaps(materialName);
            List<String> lore = new ArrayList<>();
            lore.add("&8Description:");
            lore.add("");
            lore.add("&fPrice: " + (price > 0 ? "&a$" + format(price) : "&cNot set"));
            lore.add("");
            lore.add("&f↪ &l&nCLICK&f to purchase");
            place(inv, holder, ITEM_SLOTS[i - start], materialName, "&f" + name, lore,
                    () -> openBuy(p, materialName, name, price, category, page));
        }

        ConfigurationSection nav = getConfig().getConfigurationSection("navigation");
        if (nav != null) {
            place(inv, holder, nav.getInt("back-slot", -1), nav.getString("back-material", "BARRIER"),
                    nav.getString("back-name", "&c&lBACK"), List.of(), () -> openMain(p));
            if (page > 0) place(inv, holder, nav.getInt("previous-slot", -1), "ARROW",
                    nav.getString("previous-name", "&fPrevious Page"), List.of(), () -> openCategory(p, category, page - 1));
            if (hasNext) place(inv, holder, nav.getInt("next-slot", -1), "ARROW",
                    nav.getString("next-name", "&fNext Page"), List.of(), () -> openCategory(p, category, page + 1));
        }
        fillEmpty(inv);
        p.openInventory(inv);
    }

    private Inventory create(ShopHolder holder, int size, String title) {
        holder.inventory = Bukkit.createInventory(holder, size, text(title));
        return holder.inventory;
    }

    private void place(Inventory inv, ShopHolder holder, int slot, String materialName, String name,
                       List<String> lore, Runnable action) {
        if (slot < 0 || slot >= inv.getSize()) return;
        Material material = materialName == null ? null : Material.matchMaterial(materialName);
        if (material == null || !material.isItem()) {
            getLogger().warning("Invalid material in config.yml: " + materialName);
            return;
        }
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(text(name));
        meta.lore(lore.stream().map(this::text).toList());
        // Hide armor/attack stats so tooltips show only the shop text.
        meta.setAttributeModifiers(LinkedHashMultimap.create());
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        inv.setItem(slot, stack);
        holder.actions.put(slot, action);
    }

    private void openBuy(Player p, String materialName, String name, double price, String category, int page) {
        Material material = Material.matchMaterial(materialName);
        if (material == null) return;
        // An unpriced item must never be handed out for free.
        if (price <= 0 || !Double.isFinite(price)) { notice(p, "&cThis item is not for sale yet."); return; }
        ShopHolder holder = new ShopHolder();
        create(holder, 27, "&8ꜱʜᴏᴘ » &f&lBUY");
        drawBuy(p, holder, material, name, price, 1, category, page);
        p.openInventory(holder.inventory);
    }

    // Redraws in place, so the cursor does not move when the amount changes.
    private void drawBuy(Player p, ShopHolder holder, Material material, String name, double price,
                         int amount, String category, int page) {
        Inventory inv = holder.inventory;
        inv.clear();
        holder.actions.clear();
        String total = "&fPrice: &a$" + format(price * amount);

        // Block in the middle, red "remove" panes on the left, green "add" panes on the right.
        int max = new ItemStack(material).getMaxStackSize();
        place(inv, holder, 13, material.name(), "&f" + name, List.of("&fAmount: &a" + amount, total), () -> {});
        inv.getItem(13).setAmount(amount);

        int[] steps = {1, 16, 64};
        int[] removeSlots = {11, 10, 9};
        int[] addSlots = {15, 16, 17};
        for (int i = 0; i < steps.length; i++) {
            int step = steps[i];
            if (step > max || max == 1) continue;
            place(inv, holder, removeSlots[i], "RED_STAINED_GLASS_PANE", "&c&l-" + step, List.of(),
                    () -> drawBuy(p, holder, material, name, price, Math.max(1, amount - step), category, page));
            inv.getItem(removeSlots[i]).setAmount(step);
            place(inv, holder, addSlots[i], "LIME_STAINED_GLASS_PANE", "&a&l+" + step, List.of(),
                    () -> drawBuy(p, holder, material, name, price, Math.min(max, amount + step), category, page));
            inv.getItem(addSlots[i]).setAmount(step);
        }

        place(inv, holder, 21, "RED_STAINED_GLASS_PANE", "&c&lCANCEL", List.of(), () -> openCategory(p, category, page));
        place(inv, holder, 23, "GREEN_STAINED_GLASS_PANE", "&a&lBUY", List.of("&fAmount: &a" + amount, total),
                () -> buy(p, holder, material, name, amount, price));
        fillEmpty(inv);
    }

    // Decorative glass in every unused slot. It has no action, so clicking it does nothing.
    private void fillEmpty(Inventory inv) {
        Material material = Material.matchMaterial(getConfig().getString("filler", "BLACK_STAINED_GLASS_PANE"));
        if (material == null || !material.isItem()) return;
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        meta.setHideTooltip(true);
        pane.setItemMeta(meta);
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack current = inv.getItem(i);
            if (current == null || current.getType().isAir()) inv.setItem(i, pane);
        }
    }

    private void buy(Player p, ShopHolder holder, Material material, String name, int amount, double price) {
        // Spam clicking is allowed, but capped so it cannot flood the server.
        int tick = Bukkit.getCurrentTick();
        if (tick - holder.lastBuy < getConfig().getInt("buying.cooldown-ticks", 2)) return;
        holder.lastBuy = tick;

        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) { notice(p, "&cShop economy unavailable."); return; }
        Economy economy = rsp.getProvider();
        ItemStack purchase = new ItemStack(material, amount);
        double total = price * amount;

        if (!fits(p, purchase)) {
            boolean noDrop = getConfig().getStringList("buying.no-drop-worlds").stream()
                    .anyMatch(world -> world.equalsIgnoreCase(p.getWorld().getName()));
            if (noDrop) { notice(p, "&cYour inventory is full."); return; }
            // Stop before the ground fills with item entities.
            long nearby = p.getNearbyEntities(8, 8, 8).stream().filter(entity -> entity instanceof Item).count();
            if (nearby >= getConfig().getInt("buying.max-nearby-drops", 100)) {
                notice(p, "&cToo many items on the ground. Pick some up first.");
                return;
            }
        }
        if (!economy.has(p, total)) { notice(p, "&cYou don't have enough money."); return; }
        if (!economy.withdrawPlayer(p, total).transactionSuccess()) {
            notice(p, "&cPayment failed. You were not charged.");
            return;
        }
        for (ItemStack left : p.getInventory().addItem(purchase).values()) {
            Item dropped = p.getWorld().dropItem(p.getLocation(), left);
            dropped.setOwner(p.getUniqueId()); // only the buyer can pick it up
        }
        notice(p, "&aPurchased " + amount + "x " + name + " for $" + format(total) + ".");
    }

    // Action bar instead of chat, so spam buying does not flood the chat.
    private void notice(Player p, String message) {
        p.sendActionBar(text(message));
    }

    private boolean fits(Player p, ItemStack wanted) {
        int room = 0;
        for (ItemStack slot : p.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) room += wanted.getMaxStackSize();
            else if (slot.isSimilar(wanted)) room += Math.max(0, slot.getMaxStackSize() - slot.getAmount());
            if (room >= wanted.getAmount()) return true;
        }
        return false;
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        // getHolder(false) avoids copying block data every time anyone clicks in any container.
        if (!(e.getInventory().getHolder(false) instanceof ShopHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || !(e.isLeftClick() || e.isRightClick())) return;
        // Fast clicking also sends a double-click event, which would count twice.
        if (e.getClick() == ClickType.DOUBLE_CLICK) return;
        Runnable action = holder.actions.get(e.getRawSlot());
        if (action == null) return;
        // Opening or closing inventories inside the click event is unsafe; run on the next tick.
        Bukkit.getScheduler().runTask(this, () -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder(false) == holder) action.run();
        });
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof ShopHolder) e.setCancelled(true);
    }

    private Component text(String legacy) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(legacy == null ? "" : legacy)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private String smallCaps(String materialName) {
        String normal = "ABCDEFGHIJKLMNOPQRSTUVWXYZ_";
        String small = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ ";
        StringBuilder out = new StringBuilder();
        for (char ch : materialName.toUpperCase(Locale.ROOT).toCharArray()) {
            int i = normal.indexOf(ch);
            out.append(i < 0 ? ch : small.charAt(i));
        }
        return out.toString();
    }

    private String format(double n) {
        return n == Math.rint(n) ? String.format(Locale.US, "%,.0f", n) : String.format(Locale.US, "%,.2f", n);
    }

    private static final class ShopHolder implements InventoryHolder {
        private final Map<Integer, Runnable> actions = new HashMap<>();
        private Inventory inventory;
        private int lastBuy = -1000;
        @Override public Inventory getInventory() { return inventory; }
    }
}
