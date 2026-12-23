package net.moneysmp.shop;

import net.milkbowl.vault.economy.Economy;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public final class MoneySMPShop extends JavaPlugin implements Listener {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private Economy economy;
    private final Map<UUID, Long> lastPurchaseAt = new HashMap<>();
    private NamespacedKey actionKey;
    private NamespacedKey categoryKey;
    private NamespacedKey itemKey;
    private NamespacedKey amountKey;

    @Override public void onEnable() {
        saveDefaultConfig();
        actionKey = new NamespacedKey(this, "action");
        categoryKey = new NamespacedKey(this, "category");
        itemKey = new NamespacedKey(this, "item");
        amountKey = new NamespacedKey(this, "amount");
        boolean economyReady = setupEconomy();
        if (!economyReady && getConfig().getBoolean("settings.economy-required", true)) {
            getLogger().warning("Vault economy is not registered yet. The shop will load, and purchases will retry the Vault lookup until a provider is available.");
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("shop"), "The /shop command is missing from plugin.yml").setExecutor(this::onCommand);
        Objects.requireNonNull(getCommand("shop"), "The /shop command is missing from plugin.yml").setTabCompleter(this::onTabComplete);
        validateConfiguredItems();
        getLogger().info("MoneySMPShop enabled. Vault economy: " + (economy == null ? "UNAVAILABLE" : "connected"));
    }

    private boolean setupEconomy() {
        economy = null;
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return false;
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return false;
        economy = rsp.getProvider();
        return economy != null;
    }

    private boolean hasEconomy() {
        if (economy == null) setupEconomy();
        return economy != null;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) { sender.sendMessage("Only players can open the shop."); return true; }
            if (!player.hasPermission("moneysmp.shop.use")) { player.sendMessage(color("&cYou do not have permission.")); return true; }
            openMain(player); return true;
        }
        if (!sender.hasPermission("moneysmp.shop.admin")) { sender.sendMessage(msg("admin-no-permission")); return true; }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "reload" -> { reloadConfig(); validateConfiguredItems(); if (economy == null) setupEconomy(); sender.sendMessage(msg("admin-success")); }
                case "addcategory" -> addCategory(sender, args);
                case "removecategory" -> removeCategory(sender, args);
                case "additem" -> addItem(sender, args);
                case "removeitem" -> removeItem(sender, args);
                case "edit" -> editItem(sender, args);
                default -> sender.sendMessage(color("&e/shop &7| &e/shop addcategory <id> <material> <display name> &7| &e/shop additem <category> <price> [amount] &7| &e/shop removeitem <category> <item> &7| &e/shop edit <category> <item> <price|name|description> <value> &7| &e/shop reload"));
            }
        } catch (Exception ex) {
            sender.sendMessage(msg("admin-error").replaceText(builder -> builder.matchLiteral("%error%").replacement(ex.getMessage() == null ? "invalid input" : ex.getMessage())));
        }
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("moneysmp.shop.admin")) return List.of();
        if (args.length == 1) return starts(List.of("addcategory", "removecategory", "additem", "removeitem", "edit", "reload"), args[0]);
        if (args.length == 2 && !args[0].equalsIgnoreCase("addcategory")) {
            ConfigurationSection categories = getConfig().getConfigurationSection("categories");
            return categories == null ? List.of() : starts(new ArrayList<>(categories.getKeys(false)), args[1]);
        }
        if (args.length == 3 && (args[0].equalsIgnoreCase("removeitem") || args[0].equalsIgnoreCase("edit"))) {
            ConfigurationSection sec = getConfig().getConfigurationSection("categories." + args[1].toLowerCase(Locale.ROOT) + ".items");
            return sec == null ? List.of() : starts(new ArrayList<>(sec.getKeys(false)), args[2]);
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("edit")) return starts(List.of("price", "name", "description"), args[3]);
        return List.of();
    }

    private List<String> starts(List<String> values, String prefix) {
        return values.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))).toList();
    }

    private void addCategory(CommandSender sender, String[] a) {
        if (a.length < 4) throw new IllegalArgumentException("Usage: /shop addcategory <id> <material> <display name>");
        String id = a[1].toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Category ID may contain only letters, numbers, _ and -");
        Material material = Material.matchMaterial(a[2]);
        if (material == null || !material.isItem()) throw new IllegalArgumentException("Unknown category icon material");
        if (getConfig().isConfigurationSection("categories." + id)) throw new IllegalArgumentException("Category already exists");
        getConfig().set("categories." + id + ".display-name", String.join(" ", Arrays.copyOfRange(a, 3, a.length)));
        getConfig().set("categories." + id + ".icon", material.name());
        getConfig().set("categories." + id + ".description", "&7Shop category.");
        getConfig().set("categories." + id + ".items", new LinkedHashMap<>());
        Set<Integer> occupied = new HashSet<>();
        ConfigurationSection existingButtons = getConfig().getConfigurationSection("settings.main-menu.categories");
        if (existingButtons != null) for (String key : existingButtons.getKeys(false)) occupied.add(getConfig().getInt("settings.main-menu.categories." + key + ".slot", -1));
        int mainSlot = -1;
        for (int candidate : List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25)) if (!occupied.contains(candidate)) { mainSlot = candidate; break; }
        if (mainSlot < 0) {
            getConfig().set("categories." + id, null);
            throw new IllegalArgumentException("No free category slot remains in the main menu; configure another slot first");
        }
        getConfig().set("settings.main-menu.categories." + id + ".material", material.name());
        getConfig().set("settings.main-menu.categories." + id + ".slot", mainSlot);
        saveConfig(); sender.sendMessage(msg("admin-success"));
    }

    private void removeCategory(CommandSender sender, String[] a) {
        if (a.length < 2) throw new IllegalArgumentException("Usage: /shop removecategory <id>");
        String id = a[1].toLowerCase(Locale.ROOT);
        if (!getConfig().isConfigurationSection("categories." + id)) throw new IllegalArgumentException("Category not found");
        getConfig().set("categories." + id, null); getConfig().set("settings.main-menu.categories." + id, null); saveConfig(); sender.sendMessage(msg("admin-success"));
    }

    private void addItem(CommandSender sender, String[] a) {
        if (!(sender instanceof Player p)) throw new IllegalArgumentException("Only players can add the item they are holding");
        if (a.length < 3) throw new IllegalArgumentException("Usage: /shop additem <category> <price> [amount]");
        String category = a[1].toLowerCase(Locale.ROOT);
        if (!getConfig().isConfigurationSection("categories." + category)) throw new IllegalArgumentException("Category not found");
        double price = Double.parseDouble(a[2]); validatePrice(price);
        int amount = a.length >= 4 ? Integer.parseInt(a[3]) : 1;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) throw new IllegalArgumentException("Hold the item you want to add");
        if (amount < 1 || amount > hand.getMaxStackSize()) throw new IllegalArgumentException("Amount must be between 1 and " + hand.getMaxStackSize());
        String key = hand.getType().name(); String path = "categories." + category + ".items." + key;
        if (getConfig().contains(path)) throw new IllegalArgumentException("That material is already in this category; edit or remove it first");
        int slot = nextProductSlot(category);
        ItemMeta handMeta = hand.getItemMeta();
        Component heldDisplayName = handMeta == null ? null : handMeta.displayName();
        String displayName = heldDisplayName == null ? "&f" + key.replace('_', ' ') : LEGACY.serialize(heldDisplayName);
        getConfig().set(path + ".material", key);
        getConfig().set(path + ".name", displayName);
        getConfig().set(path + ".description", "&7Shop item."); getConfig().set(path + ".price", price); getConfig().set(path + ".amount", amount);
        getConfig().set(path + ".slot", slot); saveConfig(); sender.sendMessage(msg("admin-success"));
    }

    private int nextProductSlot(String category) {
        List<Integer> slots = getConfig().getIntegerList("settings.category-menu.product-slots");
        Set<Integer> used = new HashSet<>(); ConfigurationSection items = getConfig().getConfigurationSection("categories." + category + ".items");
        if (items != null) for (String key : items.getKeys(false)) used.add(getConfig().getInt("categories." + category + ".items." + key + ".slot", -1));
        return slots.stream().filter(s -> s >= 0 && s < clampSize(getConfig().getInt("settings.category-size", 27)) && !used.contains(s))
                .filter(s -> s != getConfig().getInt("settings.category-menu.previous-slot", 18) && s != getConfig().getInt("settings.category-menu.next-slot", 26))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("No free product slot remains in this category; configure more product slots first"));
    }

    private void removeItem(CommandSender sender, String[] a) {
        if (a.length < 3) throw new IllegalArgumentException("Usage: /shop removeitem <category> <item>");
        String path = "categories." + a[1].toLowerCase(Locale.ROOT) + ".items." + a[2].toUpperCase(Locale.ROOT);
        if (!getConfig().contains(path)) throw new IllegalArgumentException("Item not found");
        getConfig().set(path, null); saveConfig(); sender.sendMessage(msg("admin-success"));
    }

    private void editItem(CommandSender sender, String[] a) {
        if (a.length < 5) throw new IllegalArgumentException("Usage: /shop edit <category> <item> <price|name|description> <value>");
        String path = "categories." + a[1].toLowerCase(Locale.ROOT) + ".items." + a[2].toUpperCase(Locale.ROOT);
        if (!getConfig().contains(path)) throw new IllegalArgumentException("Item not found");
        String value = String.join(" ", Arrays.copyOfRange(a, 4, a.length));
        switch (a[3].toLowerCase(Locale.ROOT)) {
            case "price" -> { double price = Double.parseDouble(value); validatePrice(price); getConfig().set(path + ".price", price); }
            case "name" -> getConfig().set(path + ".name", value);
            case "description" -> getConfig().set(path + ".description", value);
            default -> throw new IllegalArgumentException("Editable fields: price, name, description");
        }
        saveConfig(); sender.sendMessage(msg("admin-success"));
    }

    private void validatePrice(double price) {
        double min = Math.max(100.0, getConfig().getDouble("settings.minimum-price", 100.0));
        if (!Double.isFinite(price) || price < min) throw new IllegalArgumentException("Price must be at least " + min);
    }

    private void openMain(Player p) {
        int size = clampSize(getConfig().getInt("settings.main-size", 27));
        MenuHolder holder = new MenuHolder(MenuType.MAIN, null, null, 0, 0);
        Inventory inv = Bukkit.createInventory(holder, size, color(getConfig().getString("settings.main-title", "&8SHOP"))); holder.inventory = inv;
        fillBackground(inv);
        ConfigurationSection categories = getConfig().getConfigurationSection("categories");
        ConfigurationSection buttons = getConfig().getConfigurationSection("settings.main-menu.categories");
        if (categories != null && buttons != null) for (String id : categories.getKeys(false)) {
            String base = "settings.main-menu.categories." + id;
            if (!getConfig().contains(base + ".slot")) continue;
            int slot = getConfig().getInt(base + ".slot"); if (slot < 0 || slot >= size) continue;
            Material mat = material(getConfig().getString(base + ".material", getConfig().getString("categories." + id + ".icon", "CHEST")), Material.CHEST);
            ItemStack icon = named(mat, color(getConfig().getString("categories." + id + ".display-name", id.toUpperCase(Locale.ROOT))), List.of(color(getConfig().getString("categories." + id + ".description", "&7Shop category."))));
            tag(icon, "open-category", id, "", 0); inv.setItem(slot, icon);
        }
        p.openInventory(inv);
    }

    private void openCategory(Player p, String id, int page) {
        ConfigurationSection cat = getConfig().getConfigurationSection("categories." + id);
        if (cat == null) { openMain(p); return; }
        int size = clampSize(getConfig().getInt("settings.category-size", 27));
        String title = getConfig().getString("settings.category-menu.title-format", "&8SHOP &7» &f&l%category%").replace("%category%", cat.getString("display-name", id));
        MenuHolder holder = new MenuHolder(MenuType.CATEGORY, id, null, page, 0);
        Inventory inv = Bukkit.createInventory(holder, size, color(title)); holder.inventory = inv; fillBackground(inv);
        ConfigurationSection items = cat.getConfigurationSection("items");
        List<String> keys = items == null ? new ArrayList<>() : new ArrayList<>(items.getKeys(false));
        int previousSlot = getConfig().getInt("settings.category-menu.previous-slot", 18);
        int nextSlot = getConfig().getInt("settings.category-menu.next-slot", 26);
        List<Integer> slots = getConfig().getIntegerList("settings.category-menu.product-slots").stream()
                .filter(slot -> validSlot(slot, size) && slot != previousSlot && slot != nextSlot)
                .distinct().toList();
        int perPage = slots.size();
        if (perPage == 0) {
            p.openInventory(inv);
            p.sendMessage(color("&cNo product slots are configured for this category."));
            return;
        }
        int start = Math.max(0, page) * perPage;
        for (int i = 0; i < perPage && start + i < keys.size(); i++) {
            String key = keys.get(start + i); String path = "categories." + id + ".items." + key;
            int slot = page == 0 ? getConfig().getInt(path + ".slot", slots.get(i)) : slots.get(i);
            if (slot < 0 || slot >= size || slot == getConfig().getInt("settings.category-menu.previous-slot", 18) || slot == getConfig().getInt("settings.category-menu.next-slot", 26)) slot = slots.get(i);
            Material mat = Material.matchMaterial(getConfig().getString(path + ".material", key));
            if (mat == null || !mat.isItem()) {
                getLogger().warning("Skipping invalid shop item material at " + path + ".material");
                continue;
            }
            ItemStack stack = named(mat, color(getConfig().getString(path + ".name", "&f" + key)), itemLore(path));
            tag(stack, "select-item", id, key, getConfig().getInt(path + ".amount", 1)); inv.setItem(slot, stack);
        }
        int prev = getConfig().getInt("settings.category-menu.previous-slot", 18), next = getConfig().getInt("settings.category-menu.next-slot", 26);
        if (page > 0 && validSlot(prev, size)) { ItemStack b = named(material(getConfig().getString("settings.category-menu.previous-material"), Material.ARROW), color(getConfig().getString("settings.category-menu.previous-name")), List.of()); tag(b, "previous", id, "", 0); inv.setItem(prev, b); }
        if (start + perPage < keys.size() && validSlot(next, size)) { ItemStack b = named(material(getConfig().getString("settings.category-menu.next-material"), Material.ARROW), color(getConfig().getString("settings.category-menu.next-name")), List.of()); tag(b, "next", id, "", 0); inv.setItem(next, b); }
        p.openInventory(inv);
    }

    private List<Component> itemLore(String path) {
        List<Component> lore = new ArrayList<>(); String desc = getConfig().getString(path + ".description", "");
        lore.add(color(getConfig().getString("settings.text.description-label", "&7Description:")));
        if (!desc.isBlank()) lore.add(color(desc));
        double price = getConfig().getDouble(path + ".price", -1);
        lore.add(color(getConfig().getString("settings.text.price-lore", "&aPrice: %currency%%price%").replace("%currency%", getConfig().getString("settings.currency-symbol", "$" )).replace("%price%", format(price))));
        lore.add(color(getConfig().getString("settings.text.purchase-hint", "&eClick to purchase")));
        return lore;
    }

    private void openConfirm(Player p, String category, String item, int amount) {
        String path = "categories." + category + ".items." + item;
        if (!getConfig().contains(path)) { openCategory(p, category, 0); return; }
        int size = clampSize(getConfig().getInt("settings.purchase-menu.size", 27));
        MenuHolder holder = new MenuHolder(MenuType.CONFIRM, category, item, 0, amount);
        Inventory inv = Bukkit.createInventory(holder, size, color(getConfig().getString("settings.purchase-menu.title", "&8CONFIRM PURCHASE"))); holder.inventory = inv; fillBackground(inv);
        Material product = Material.matchMaterial(getConfig().getString(path + ".material", item));
        if (product == null || !product.isItem()) {
            p.sendMessage(msg("invalid-price"));
            openCategory(p, category, 0);
            return;
        }
        amount = Math.max(1, Math.min(Math.min(64, product.getMaxStackSize()), amount));
        ItemStack center = named(product, color(getConfig().getString(path + ".name", "&f" + item)), itemLore(path));
        int itemSlot = getConfig().getInt("settings.purchase-menu.item-slot", 13); if (validSlot(itemSlot, size)) inv.setItem(itemSlot, center);
        List<Integer> adds = getConfig().getIntegerList("settings.purchase-menu.add-amounts"), addSlots = getConfig().getIntegerList("settings.purchase-menu.add-slots");
        for (int i = 0; i < Math.min(adds.size(), addSlots.size()); i++) putQuantityButton(inv, addSlots.get(i), "add", adds.get(i), category, item, amount);
        List<Integer> removes = getConfig().getIntegerList("settings.purchase-menu.remove-amounts"), removeSlots = getConfig().getIntegerList("settings.purchase-menu.remove-slots");
        for (int i = 0; i < Math.min(removes.size(), removeSlots.size()); i++) putQuantityButton(inv, removeSlots.get(i), "remove", removes.get(i), category, item, amount);
        int confirmSlot = getConfig().getInt("settings.purchase-menu.confirm-slot", 23), cancelSlot = getConfig().getInt("settings.purchase-menu.cancel-slot", 21);
        double unit = getConfig().getDouble(path + ".price", -1); double total = unit * amount;
        if (validSlot(confirmSlot, size)) { List<Component> lore = getConfig().getStringList("settings.purchase-menu.confirm-lore").stream().map(s -> color(s.replace("%price%", format(total)).replace("%currency%", getConfig().getString("settings.currency-symbol", "$")))).toList(); ItemStack yes = named(material(getConfig().getString("settings.purchase-menu.confirm-material"), Material.LIME_SHULKER_BOX), color(getConfig().getString("settings.purchase-menu.confirm-name", "&a&lPURCHASE")), lore); tag(yes, "confirm", category, item, amount); inv.setItem(confirmSlot, yes); }
        if (validSlot(cancelSlot, size)) { ItemStack no = named(material(getConfig().getString("settings.purchase-menu.cancel-material"), Material.RED_SHULKER_BOX), color(getConfig().getString("settings.purchase-menu.cancel-name", "&c&lCANCEL")), getConfig().getStringList("settings.purchase-menu.cancel-lore").stream().map(MoneySMPShop::color).toList()); tag(no, "cancel", category, item, amount); inv.setItem(cancelSlot, no); }
        p.openInventory(inv);
    }

    private void putQuantityButton(Inventory inv, int slot, String action, int delta, String category, String item, int current) {
        if (!validSlot(slot, inv.getSize()) || delta <= 0) return;
        boolean add = action.equals("add"); String matPath = "settings.purchase-menu." + (add ? "add-material" : "remove-material");
        String namePath = "settings.purchase-menu." + (add ? "add-name" : "remove-name");
        String name = getConfig().getString(namePath, add ? "&aAdd '%amount%'" : "&cRemove '%amount%'").replace("%amount%", String.valueOf(delta));
        ItemStack button = named(material(getConfig().getString(matPath), add ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE), color(name), List.of());
        tag(button, action + ":" + delta, category, item, current); inv.setItem(slot, button);
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !(e.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        ItemStack clicked = e.getCurrentItem(); if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        String category = clicked.getItemMeta().getPersistentDataContainer().get(categoryKey, PersistentDataType.STRING);
        String item = clicked.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        int amount = clicked.getItemMeta().getPersistentDataContainer().getOrDefault(amountKey, PersistentDataType.INTEGER, 1);
        if (action.equals("open-category")) openCategory(p, category, 0);
        else if (action.equals("select-item")) openConfirm(p, category, item, Math.max(1, amount));
        else if (action.equals("previous")) openCategory(p, category, Math.max(0, holder.page - 1));
        else if (action.equals("next")) openCategory(p, category, holder.page + 1);
        else if (action.equals("cancel")) openCategory(p, category, 0);
        else if (action.equals("confirm")) purchase(p, category, item, amount);
        else if (action.startsWith("add:") || action.startsWith("remove:")) {
            int delta = Integer.parseInt(action.substring(action.indexOf(':') + 1));
            if (delta <= 0 || !getConfig().contains("categories." + category + ".items." + item)) return;
            Material selected = Material.matchMaterial(getConfig().getString("categories." + category + ".items." + item + ".material", item));
            if (selected == null || !selected.isItem()) { p.sendMessage(msg("invalid-price")); return; }
            int maximum = Math.min(64, selected.getMaxStackSize());
            int next = action.startsWith("add:") ? (int) Math.min(maximum, (long) amount + delta) : (int) Math.max(1L, (long) amount - delta);
            openConfirm(p, category, item, next);
        }
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) e.setCancelled(true);
    }

    private void purchase(Player p, String category, String item, int amount) {
        String path = "categories." + category + ".items." + item;
        if (!getConfig().contains(path)) { p.closeInventory(); return; }
        double unit = getConfig().getDouble(path + ".price", -1);
        double min = Math.max(100.0, getConfig().getDouble("settings.minimum-price", 100));
        if (!Double.isFinite(unit) || unit < min) { p.sendMessage(msg("invalid-price")); return; }
        if (!hasEconomy()) { p.sendMessage(msg("no-economy")); return; }

        String worldName = p.getWorld().getName();
        String worldPath = "settings.purchase.worlds." + worldName;
        long cooldown = Math.max(0L, getConfig().getLong(worldPath + ".cooldown-millis",
                getConfig().getLong("settings.purchase.cooldown-millis", 750L)));
        long now = System.currentTimeMillis();
        long previous = lastPurchaseAt.getOrDefault(p.getUniqueId(), 0L);
        long remaining = cooldown - (now - previous);
        if (previous > 0L && remaining > 0L) {
            p.sendMessage(msg("purchase-cooldown").replaceText(b -> b.matchLiteral("%seconds%")
                    .replacement(String.format(Locale.US, "%.1f", remaining / 1000.0))));
            return;
        }

        Material mat = Material.matchMaterial(getConfig().getString(path + ".material", item));
        if (mat == null || !mat.isItem()) { p.sendMessage(msg("invalid-price")); return; }
        final int quantity = Math.max(1, Math.min(Math.min(64, mat.getMaxStackSize()), amount));
        double total = unit * quantity;
        if (!Double.isFinite(total) || total <= 0 || !economy.has(p, total)) {
            p.sendMessage(msg("insufficient-funds")); return;
        }

        boolean overfill = isOverfillEnabled(p);
        ItemStack reward = new ItemStack(mat, quantity);
        if (!overfill) {
            Inventory simulation = Bukkit.createInventory(null, 36);
            ItemStack[] storage = p.getInventory().getStorageContents();
            for (int i = 0; i < Math.min(storage.length, simulation.getSize()); i++) {
                simulation.setItem(i, storage[i] == null ? null : storage[i].clone());
            }
            if (!simulation.addItem(reward.clone()).isEmpty()) {
                p.sendMessage(color("&cYour inventory is full.")); return;
            }
        }

        var response = economy.withdrawPlayer(p, total);
        if (!response.transactionSuccess()) { p.sendMessage(msg("insufficient-funds")); return; }

        ItemStack[] beforeDelivery = p.getInventory().getStorageContents();
        List<org.bukkit.entity.Item> droppedItems = new ArrayList<>();
        try {
            Map<Integer, ItemStack> overflow = p.getInventory().addItem(reward);
            if (!overflow.isEmpty()) {
                if (!overfill) {
                    p.getInventory().setStorageContents(beforeDelivery);
                    var refund = economy.depositPlayer(p, total);
                    if (!refund.transactionSuccess()) {
                        getLogger().severe("Could not refund " + total + " to " + p.getName() + " after failed item delivery.");
                        p.sendMessage(color("&cPurchase delivery failed and refund failed. Contact an administrator."));
                    } else {
                        p.sendMessage(color("&cYour inventory is full. Your money was refunded."));
                    }
                    return;
                }
                for (ItemStack stack : overflow.values()) {
                    if (stack != null && !stack.getType().isAir() && stack.getAmount() > 0) {
                        droppedItems.add(p.getWorld().dropItemNaturally(p.getLocation(), stack));
                    }
                }
            }
        } catch (RuntimeException deliveryError) {
            for (org.bukkit.entity.Item dropped : droppedItems) dropped.remove();
            p.getInventory().setStorageContents(beforeDelivery);
            var refund = economy.depositPlayer(p, total);
            getLogger().severe("Item delivery failed for " + p.getName() + ": " + deliveryError.getMessage());
            p.sendMessage(color(refund.transactionSuccess()
                    ? "&cPurchase failed. Your money was refunded."
                    : "&cPurchase and refund failed. Contact an administrator immediately."));
            return;
        }

        lastPurchaseAt.put(p.getUniqueId(), now);
        p.sendMessage(msg("purchase-success")
                .replaceText(b -> b.matchLiteral("%amount%").replacement(String.valueOf(quantity)))
                .replaceText(b -> b.matchLiteral("%item%").replacement(item.replace('_', ' ')))
                .replaceText(b -> b.matchLiteral("%currency%").replacement(getConfig().getString("settings.currency-symbol", "$")))
                .replaceText(b -> b.matchLiteral("%price%").replacement(format(total))));
        if (!droppedItems.isEmpty()) {
            p.sendMessage(msg("overflow-dropped").replaceText(b -> b.matchLiteral("%amount%")
                    .replacement(String.valueOf(droppedItems.stream().mapToInt(drop -> drop.getItemStack().getAmount()).sum()))));
        }
        openCategory(p, category, 0);
    }

    private boolean isOverfillEnabled(Player player) {
        String world = player.getWorld().getName();
        String worldPath = "settings.purchase.worlds." + world + ".overfill";
        if (getConfig().contains(worldPath)) return getConfig().getBoolean(worldPath);
        if (getConfig().getStringList("settings.purchase.overfill.disabled-worlds").contains(world)) return false;
        return getConfig().getBoolean("settings.purchase.overfill.enabled", true);
    }

    private void validateConfiguredItems() {
        ConfigurationSection categories = getConfig().getConfigurationSection("categories");
        if (categories == null) {
            getLogger().warning("No categories are configured. The shop will open empty.");
            return;
        }
        double minimum = getConfig().getDouble("settings.minimum-price", 100.0);
        for (String category : categories.getKeys(false)) {
            ConfigurationSection items = categories.getConfigurationSection(category + ".items");
            if (items == null) continue;
            for (String key : items.getKeys(false)) {
                String path = "categories." + category + ".items." + key;
                Material material = Material.matchMaterial(getConfig().getString(path + ".material", key));
                double price = getConfig().getDouble(path + ".price", -1);
                int amount = getConfig().getInt(path + ".amount", 1);
                if (material == null || !material.isItem()) {
                    getLogger().warning("Skipping invalid item material at " + path + ".material");
                    continue;
                }
                if (!Double.isFinite(price) || price < minimum) getLogger().warning("Item " + path + " has a price below the configured minimum or an invalid price; it cannot be purchased.");
                if (amount < 1 || amount > Math.min(64, material.getMaxStackSize())) getLogger().warning("Item " + path + " has an invalid amount; it will be clamped when opened.");
            }
        }
    }

    private void fillBackground(Inventory inv) {
        if (!getConfig().getBoolean("settings.background.enabled", true)) return;
        ItemStack pane = named(material(getConfig().getString("settings.background.material", "BLACK_STAINED_GLASS_PANE"), Material.BLACK_STAINED_GLASS_PANE), color(getConfig().getString("settings.background.name", " ")), List.of());
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane.clone());
    }

    private void tag(ItemStack stack, String action, String category, String item, int amount) {
        ItemMeta meta = stack.getItemMeta(); meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        meta.getPersistentDataContainer().set(categoryKey, PersistentDataType.STRING, category);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, item);
        meta.getPersistentDataContainer().set(amountKey, PersistentDataType.INTEGER, amount); stack.setItemMeta(meta);
    }

    private ItemStack named(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta(); meta.displayName(name); if (!lore.isEmpty()) meta.lore(lore); item.setItemMeta(meta); return item;
    }
    private Material material(String name, Material fallback) { Material m = name == null ? null : Material.matchMaterial(name); return m != null && m.isItem() ? m : fallback; }
    private boolean validSlot(int slot, int size) { return slot >= 0 && slot < size; }
    private int clampSize(int size) { return Math.max(9, Math.min(54, ((size + 8) / 9) * 9)); }
    private static Component color(String text) { return LEGACY.deserialize(text == null ? "" : text); }
    private Component msg(String key) { return color(getConfig().getString("settings.text." + key, "&c" + key)); }
    private String format(double value) { return String.format(Locale.US, "%,.2f", value).replaceAll("\\.00$", ""); }

    private enum MenuType { MAIN, CATEGORY, CONFIRM }
    private static final class MenuHolder implements InventoryHolder {
        private final MenuType type; private final String category; private final String item; private final int page; private final int amount; private Inventory inventory;
        private MenuHolder(MenuType type, String category, String item, int page, int amount) { this.type = type; this.category = category; this.item = item; this.page = page; this.amount = amount; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
