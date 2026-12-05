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
    private Method vaultGetBalanceMethod;
    private Method vaultWithdrawMethod;
    private Method vaultDepositMethod;
    private Method vaultFormatMethod;
    private Method vaultResponseSuccessMethod;

    private Object playerPointsApi;
    private Method ppLookMethod;
    private Method ppTakeMethod;
    private Method ppGiveMethod;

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
        vaultGetBalanceMethod = null;
        vaultWithdrawMethod = null;
        vaultDepositMethod = null;
        vaultFormatMethod = null;
        vaultResponseSuccessMethod = null;
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            Class<?> respClass = Class.forName("net.milkbowl.vault.economy.EconomyResponse");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp != null) {
                Object provider = rsp.getProvider();
                if (provider != null) {
                    vaultGetBalanceMethod = econClass.getMethod("getBalance", OfflinePlayer.class);
                    vaultWithdrawMethod = econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
                    vaultDepositMethod = econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
                    vaultFormatMethod = econClass.getMethod("format", double.class);
                    vaultResponseSuccessMethod = respClass.getMethod("transactionSuccess");
                    vaultEconomy = provider;
                    plugin.getLogger().info("已成功掛載 Vault 經濟系統。");
                }
            }
        } catch (ClassNotFoundException ignored) {
            // 伺服器未安裝 Vault
        } catch (Exception e) {
            vaultEconomy = null;
            plugin.getLogger().warning("掛載 Vault 失敗：" + e.getMessage());
        }
    }

    private void hookPlayerPoints() {
        playerPointsApi = null;
        ppLookMethod = null;
        ppTakeMethod = null;
        ppGiveMethod = null;
        try {
            Plugin ppPlugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
            if (ppPlugin != null && ppPlugin.isEnabled()) {
                Method getApi = ppPlugin.getClass().getMethod("getAPI");
                Object api = getApi.invoke(ppPlugin);
                if (api != null) {
                    Class<?> apiClass = api.getClass();
                    ppLookMethod = apiClass.getMethod("look", UUID.class);
                    ppTakeMethod = apiClass.getMethod("take", UUID.class, int.class);
                    ppGiveMethod = apiClass.getMethod("give", UUID.class, int.class);
                    playerPointsApi = api;
                    plugin.getLogger().info("已成功掛載 PlayerPoints 點數系統。");
                }
            }
        } catch (Exception e) {
            playerPointsApi = null;
            ppLookMethod = null;
            ppTakeMethod = null;
            ppGiveMethod = null;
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
        if (player == null || type == null || !isAvailable(type)) return 0.0;
        try {
            if (type == CurrencyType.VAULT) {
                Object res = vaultGetBalanceMethod.invoke(vaultEconomy, player);
                return res instanceof Number n ? n.doubleValue() : 0.0;
            } else {
                Object res = ppLookMethod.invoke(playerPointsApi, player.getUniqueId());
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
        if (player == null || type == null || !isAvailable(type)) return false;
        try {
            if (type == CurrencyType.VAULT) {
                double bal = getBalance(player, CurrencyType.VAULT);
                if (bal < amount) return false;
                Object resp = vaultWithdrawMethod.invoke(vaultEconomy, player, amount);
                return isVaultSuccess(resp);
            } else {
                int points = (int) Math.ceil(amount);
                double bal = getBalance(player, CurrencyType.PLAYER_POINTS);
                if (bal < points) return false;
                return Boolean.TRUE.equals(ppTakeMethod.invoke(playerPointsApi, player.getUniqueId(), points));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("扣款失敗 (" + type + "): " + e.getMessage());
            return false;
        }
    }

    /**
     * 退款補償玩家貨幣，成功回傳 true，失敗回傳 false。
     */
    public boolean refund(OfflinePlayer player, CurrencyType currency, double amount) {
        if (amount <= 0) return true;
        if (player == null || currency == null || !isAvailable(currency)) return false;
        try {
            if (currency == CurrencyType.VAULT) {
                Object resp = vaultDepositMethod.invoke(vaultEconomy, player, amount);
                return isVaultSuccess(resp);
            } else {
                int points = (int) Math.ceil(amount);
                if (points <= 0) return true;
                return Boolean.TRUE.equals(ppGiveMethod.invoke(playerPointsApi, player.getUniqueId(), points));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("退款失敗 (" + currency + "): " + e.getMessage());
            return false;
        }
    }

    private boolean isVaultSuccess(Object response) throws Exception {
        if (response == null) return false;
        if (vaultResponseSuccessMethod != null) {
            return Boolean.TRUE.equals(vaultResponseSuccessMethod.invoke(response));
        }
        Method m = response.getClass().getMethod("transactionSuccess");
        return Boolean.TRUE.equals(m.invoke(response));
    }

    public String formatPrice(CurrencyType type, double amount) {
        return formatPrice(amount, type, true);
    }

    public String formatPrice(double amount, CurrencyType currency) {
        return formatPrice(amount, currency, true);
    }

    public String formatPrice(CurrencyType currency, double amount, boolean isZh) {
        return formatPrice(amount, currency, isZh);
    }

    public String formatPrice(double amount, CurrencyType currency, boolean isZh) {
        if (currency == CurrencyType.PLAYER_POINTS) {
            return ((int) Math.ceil(amount)) + (isZh ? " 點數" : " Points");
        }
        if (isAvailable(CurrencyType.VAULT) && vaultFormatMethod != null) {
            try {
                Object res = vaultFormatMethod.invoke(vaultEconomy, amount);
                if (res != null) return res.toString();
            } catch (Exception ignored) {
            }
        }
        String formatted = amount == Math.floor(amount) ? String.format("%.0f", amount) : String.format("%.2f", amount);
        return formatted + (isZh ? " 金幣" : " Coins");
    }
}
