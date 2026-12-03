package dev.avery.acheckin.economy;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 經濟系統橋接服務（軟依賴 Vault 與 PlayerPoints，透過反射呼叫以避免編譯與載入期強依賴）。
 */
public class EconomyService {
    private final JavaPlugin plugin;
    private Object vaultEconomy;
    private Object playerPointsApi;

    public EconomyService(JavaPlugin plugin) {
        this.plugin = plugin;
        hook();
    }

    /**
     * 重新偵測伺服器上可用的經濟服務。
     */
    public void hook() {
        hookVault();
        hookPlayerPoints();
    }

    private void hookVault() {
        vaultEconomy = null;
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp != null) {
                vaultEconomy = rsp.getProvider();
                plugin.getLogger().info("已成功掛載 Vault 經濟系統。");
            }
        } catch (ClassNotFoundException ignored) {
            // 伺服器未安裝 Vault
        } catch (Exception e) {
            plugin.getLogger().warning("掛載 Vault 失敗：" + e.getMessage());
        }
    }

    private void hookPlayerPoints() {
        playerPointsApi = null;
        try {
            Plugin ppPlugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
            if (ppPlugin != null && ppPlugin.isEnabled()) {
                Method getApi = ppPlugin.getClass().getMethod("getAPI");
                playerPointsApi = getApi.invoke(ppPlugin);
                plugin.getLogger().info("已成功掛載 PlayerPoints 點數系統。");
            }
        } catch (Exception e) {
            plugin.getLogger().warning("掛載 PlayerPoints 失敗：" + e.getMessage());
        }
    }

    public boolean isAvailable(CurrencyType type) {
        if (type == CurrencyType.VAULT && vaultEconomy == null) {
            hookVault();
        } else if (type == CurrencyType.PLAYER_POINTS && playerPointsApi == null) {
            hookPlayerPoints();
        }
        return type == CurrencyType.VAULT ? vaultEconomy != null : playerPointsApi != null;
    }

    public double getBalance(Player player, CurrencyType type) {
        if (!isAvailable(type)) return 0.0;
        try {
            if (type == CurrencyType.VAULT) {
                Method m = vaultEconomy.getClass().getMethod("getBalance", OfflinePlayer.class);
                Object res = m.invoke(vaultEconomy, player);
                return res instanceof Number n ? n.doubleValue() : 0.0;
            } else {
                Method m = playerPointsApi.getClass().getMethod("look", UUID.class);
                Object res = m.invoke(playerPointsApi, player.getUniqueId());
                return res instanceof Number n ? n.doubleValue() : 0.0;
            }
        } catch (Exception e) {
            plugin.getLogger().warning("查詢餘額失敗 (" + type + "): " + e.getMessage());
            return 0.0;
        }
    }

    /**
     * 嘗試扣除玩家貨幣，成功回傳 true，餘額不足或服務異常回傳 false。
     */
    public boolean withdraw(Player player, CurrencyType type, double amount) {
        if (amount <= 0) return true;
        if (!isAvailable(type)) return false;
        try {
            if (type == CurrencyType.VAULT) {
                double bal = getBalance(player, CurrencyType.VAULT);
                if (bal < amount) return false;
                Method m = vaultEconomy.getClass().getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
                Object resp = m.invoke(vaultEconomy, player, amount);
                Method successMethod = resp.getClass().getMethod("transactionSuccess");
                return Boolean.TRUE.equals(successMethod.invoke(resp));
            } else {
                int points = (int) Math.ceil(amount);
                double bal = getBalance(player, CurrencyType.PLAYER_POINTS);
                if (bal < points) return false;
                Method m = playerPointsApi.getClass().getMethod("take", UUID.class, int.class);
                return Boolean.TRUE.equals(m.invoke(playerPointsApi, player.getUniqueId(), points));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("扣款失敗 (" + type + "): " + e.getMessage());
            return false;
        }
    }

    public String formatPrice(CurrencyType type, double amount) {
        if (type == CurrencyType.PLAYER_POINTS) {
            return ((int) Math.ceil(amount)) + " 點數";
        }
        if (isAvailable(CurrencyType.VAULT)) {
            try {
                Method m = vaultEconomy.getClass().getMethod("format", double.class);
                Object res = m.invoke(vaultEconomy, amount);
                if (res != null) return res.toString();
            } catch (Exception ignored) {
            }
        }
        return amount == Math.floor(amount) ? String.format("%.0f 金幣", amount) : String.format("%.2f 金幣", amount);
    }
}
