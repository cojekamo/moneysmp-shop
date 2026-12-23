package net.moneysmp.auth;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MoneySMPAuth extends JavaPlugin implements Listener {
    private Object authMeApi;
    private Method isRegisteredMethod;
    private Method isAuthenticatedMethod;
    private boolean apiWarningLogged;
    private final Map<UUID, Long> nextPromptAt = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (Bukkit.getPluginManager().getPlugin("AuthMe") == null) {
            getLogger().severe("AuthMeReloaded is required. Disabling MoneySMPAuth.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        if (!resolveApiMethods()) {
            getLogger().severe("Could not find AuthMe API v3. Install a current AuthMeReloaded build. Disabling MoneySMPAuth.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, this);
        long refreshTicks = Math.max(10L, getConfig().getLong("display.refresh-ticks", 20L));
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) updatePrompt(player);
        }, 10L, refreshTicks);

        getLogger().info("MoneySMPAuth enabled. Authentication is handled by AuthMe; this plugin only displays the login/register prompt.");
    }

    private boolean resolveApiMethods() {
        try {
            Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Method getInstance = apiClass.getMethod("getInstance");
            Object instance = getInstance.invoke(null);
            if (instance == null) return true; // AuthMe may still be finishing initialization; retry on the scheduled task.
            authMeApi = instance;
            isRegisteredMethod = apiClass.getMethod("isRegistered", String.class);
            isAuthenticatedMethod = apiClass.getMethod("isAuthenticated", Player.class);
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException exception) {
            return false;
        } catch (ReflectiveOperationException exception) {
            getLogger().warning("AuthMe API is not ready yet: " + exception.getMessage());
            return true;
        }
    }

    private Object getApi() throws ReflectiveOperationException {
        if (authMeApi != null) return authMeApi;
        Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
        Object instance = apiClass.getMethod("getInstance").invoke(null);
        if (instance != null) {
            authMeApi = instance;
            isRegisteredMethod = apiClass.getMethod("isRegistered", String.class);
            isAuthenticatedMethod = apiClass.getMethod("isAuthenticated", Player.class);
        }
        return instance;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> updatePrompt(event.getPlayer()), 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        nextPromptAt.remove(event.getPlayer().getUniqueId());
    }

    private void updatePrompt(Player player) {
        if (!player.isOnline()) return;
        if (!getConfig().getBoolean("display.enabled", true)) {
            if (nextPromptAt.remove(player.getUniqueId()) != null) player.resetTitle();
            return;
        }
        try {
            Object api = getApi();
            if (api == null) return;

            boolean registered = (boolean) isRegisteredMethod.invoke(api, player.getName());
            boolean authenticated = registered && (boolean) isAuthenticatedMethod.invoke(api, player);

            if (authenticated) {
                if (nextPromptAt.remove(player.getUniqueId()) != null) player.resetTitle();
                return;
            }

            long now = System.currentTimeMillis();
            long next = nextPromptAt.getOrDefault(player.getUniqueId(), 0L);
            if (now < next) return;

            String titlePath = registered ? "display.login-title" : "display.register-title";
            String subtitlePath = registered ? "display.login-subtitle" : "display.register-subtitle";
            String title = color(getConfig().getString(titlePath,
                    registered ? "&a/login &f[password]" : "&a/register &f[password] [password]"));
            String subtitle = color(getConfig().getString(subtitlePath, "&7Authenticate to continue."));
            int stay = Math.max(10, getConfig().getInt("display.stay-ticks", 50));
            int fadeOut = Math.max(0, getConfig().getInt("display.fade-out-ticks", 5));
            player.sendTitle(title, subtitle, 0, stay, fadeOut);

            long refreshMillis = Math.max(500L, getConfig().getLong("display.refresh-ticks", 20L) * 50L);
            nextPromptAt.put(player.getUniqueId(), now + refreshMillis);
        } catch (ReflectiveOperationException | ClassCastException exception) {
            if (!apiWarningLogged) {
                apiWarningLogged = true;
                getLogger().severe("Could not read the AuthMe authentication state. Check that AuthMeReloaded exposes API v3: " + exception.getMessage());
            }
        }
    }

    private String color(String input) {
        return input == null ? "" : input.replace('&', '§');
    }
}
