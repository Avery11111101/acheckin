package dev.avery.acheckin.gui;

import dev.avery.acheckin.i18n.MessageManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 聊天室輸入提示管理器，供箱子 GUI 進行精確數值、驗證重試或名稱輸入（含 60 秒自動逾時）。
 */
public class ChatPromptManager implements Listener {
    public static final long DEFAULT_TIMEOUT_TICKS = 60L * 20L;
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    /**
     * 驗證並套用聊天室輸入的回呼介面。
     * 回傳 null 表示驗證通過並已處理完成；回傳非 null 的 MiniMessage 錯誤字串表示失敗，將提示錯誤並保留輸入狀態供管理員重試。
     */
    @FunctionalInterface
    public interface PromptValidator {
        String validateAndApply(String input);
    }

    /**
     * 單次聊天輸入工作階段的獨立監聽器，採雙事件與雙優先級防外洩並在下個 tick 延遲註銷。
     */
    public final class PromptSession implements Listener {
        private final UUID playerUuid;
        private final String promptTextMm;
        private final PromptValidator validator;
        private final Runnable onCancel;
        private final AtomicBoolean handled = new AtomicBoolean(false);
        private final AtomicBoolean unregisterScheduled = new AtomicBoolean(false);
        private volatile BukkitTask timeoutTask;

        PromptSession(UUID playerUuid, String promptTextMm, PromptValidator validator, Runnable onCancel) {
            this.playerUuid = playerUuid;
            this.promptTextMm = promptTextMm;
            this.validator = validator;
            this.onCancel = onCancel;
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onAsyncChatLowest(AsyncChatEvent event) {
            if (!event.getPlayer().getUniqueId().equals(playerUuid)) {
                return;
            }
            event.setCancelled(true);
            event.viewers().clear();
            handleInput(event.getPlayer(), PLAIN.serialize(event.message()).trim());
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onAsyncChatHighest(AsyncChatEvent event) {
            if (!event.getPlayer().getUniqueId().equals(playerUuid)) {
                return;
            }
            event.setCancelled(true);
            event.viewers().clear();
        }

        @SuppressWarnings("deprecation")
        @EventHandler(priority = EventPriority.LOWEST)
        public void onAsyncPlayerChatLowest(AsyncPlayerChatEvent event) {
            if (!event.getPlayer().getUniqueId().equals(playerUuid)) {
                return;
            }
            event.setCancelled(true);
            event.getRecipients().clear();
            handleInput(event.getPlayer(), event.getMessage().trim());
        }

        @SuppressWarnings("deprecation")
        @EventHandler(priority = EventPriority.HIGHEST)
        public void onAsyncPlayerChatHighest(AsyncPlayerChatEvent event) {
            if (!event.getPlayer().getUniqueId().equals(playerUuid)) {
                return;
            }
            event.setCancelled(true);
            event.getRecipients().clear();
        }

        private void handleInput(Player player, String text) {
            if (!handled.compareAndSet(false, true)) {
                return;
            }
            sessions.remove(playerUuid, this);
            cancelTimeout();
            scheduleUnregister();

            if (plugin == null || !plugin.isEnabled()) {
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!player.hasPermission("acheckin.admin")) {
                    messageManager.send(player, "admin.no-permission");
                    return;
                }
                if (text.equalsIgnoreCase("cancel") || text.equals("取消")) {
                    messageManager.send(player, "admin-gui.chat-cancelled");
                    if (onCancel != null) {
                        onCancel.run();
                    }
                    return;
                }
                String errorMm = validator.validateAndApply(text);
                if (errorMm != null) {
                    messageManager.send(player, "admin-gui.chat-invalid-input", Map.of("%error%", errorMm));
                    startSession(player, promptTextMm, validator, onCancel, false);
                }
            });
        }

        void cancelTimeout() {
            BukkitTask task = timeoutTask;
            if (task != null) {
                try {
                    task.cancel();
                } catch (Exception ignored) {
                }
            }
        }

        void scheduleUnregister() {
            if (!unregisterScheduled.compareAndSet(false, true)) {
                return;
            }
            // 必須延遲至主執行緒下一個 tick 再註銷，確保同事件鏈的 HIGHEST 優先級仍可執行防外洩攔截
            if (plugin != null && plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> HandlerList.unregisterAll(this));
            } else {
                HandlerList.unregisterAll(this);
            }
        }
    }

    private final JavaPlugin plugin;
    private final MessageManager messageManager;
    private final Map<UUID, PromptSession> sessions = new ConcurrentHashMap<>();

    public ChatPromptManager(JavaPlugin plugin, MessageManager messageManager) {
        this.plugin = plugin;
        this.messageManager = messageManager;
    }

    /**
     * 關閉玩家當前箱子並要求在聊天室輸入文字；輸入 cancel 或 取消 可中止。
     */
    public void prompt(Player player, String promptTextMm, Consumer<String> onInput, Runnable onCancel) {
        promptValidated(player, promptTextMm, input -> {
            if (onInput != null) {
                onInput.accept(input);
            }
            return null;
        }, onCancel);
    }

    /**
     * 關閉玩家當前箱子並要求在聊天室輸入經過驗證的文字。
     * 驗證失敗時會發送錯誤訊息並自動重啟同一輸入提示，避免靜默跳回選單。
     */
    public void promptValidated(Player player, String promptTextMm, PromptValidator validator, Runnable onCancel) {
        startSession(player, promptTextMm, validator, onCancel, true);
    }

    private void startSession(Player player, String promptTextMm, PromptValidator validator, Runnable onCancel, boolean closeInv) {
        UUID uuid = player.getUniqueId();
        PromptSession previous = sessions.remove(uuid);
        if (previous != null) {
            boolean won = previous.handled.compareAndSet(false, true);
            previous.cancelTimeout();
            previous.scheduleUnregister();
            if (won && previous.onCancel != null) {
                previous.onCancel.run();
            }
        }

        if (closeInv) {
            returnCursorSafely(player);
            player.closeInventory();
        }

        PromptSession session = new PromptSession(uuid, promptTextMm, validator, onCancel);
        sessions.put(uuid, session);

        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getPluginManager().registerEvents(session, plugin);
            session.timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!session.handled.compareAndSet(false, true)) {
                    return;
                }
                sessions.remove(uuid, session);
                session.scheduleUnregister();
                if (player.isOnline()) {
                    messageManager.send(player, "admin-gui.chat-timeout");
                    if (session.onCancel != null) {
                        session.onCancel.run();
                    }
                }
            }, DEFAULT_TIMEOUT_TICKS);
        }

        messageManager.send(player, "admin-gui.chat-prompt", Map.of("%prompt%", promptTextMm));
    }

    private void returnCursorSafely(Player player) {
        ItemStack cursor = player.getItemOnCursor();
        if (cursor == null || cursor.getType().isAir()) return;
        ItemStack copy = cursor.clone();
        player.setItemOnCursor(null);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(copy);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PromptSession session = sessions.remove(event.getPlayer().getUniqueId());
        if (session != null) {
            session.handled.set(true);
            session.cancelTimeout();
            session.scheduleUnregister();
        }
    }
}
