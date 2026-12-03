package dev.avery.acheckin.gui;

import dev.avery.acheckin.i18n.MessageManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 聊天室輸入提示管理器，供箱子 GUI 進行精確數值或名稱輸入。
 */
public class ChatPromptManager implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private record PromptSession(Consumer<String> onInput, Runnable onCancel) {}

    private final JavaPlugin plugin;
    private final MessageManager messageManager;
    private final Map<UUID, PromptSession> sessions = new ConcurrentHashMap<>();

    public ChatPromptManager(JavaPlugin plugin, MessageManager messageManager) {
        this.plugin = plugin;
        this.messageManager = messageManager;
    }

    /**
     * 關閉玩家當前箱子並要求在聊天室輸入文字；輸入 cancel 可取消。
     */
    public void prompt(Player player, String promptTextMm, Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        sessions.put(player.getUniqueId(), new PromptSession(onInput, onCancel));
        messageManager.send(player, "admin-gui.chat-prompt", Map.of("%prompt%", promptTextMm));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        PromptSession session = sessions.remove(player.getUniqueId());
        if (session == null) return;

        event.setCancelled(true);
        String text = PLAIN.serialize(event.message()).trim();

        Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
            if (!player.isOnline()) return;
            if (!player.hasPermission("acheckin.admin")) {
                messageManager.send(player, "admin.no-permission");
                return;
            }
            if (text.equalsIgnoreCase("cancel") || text.equals("取消")) {
                messageManager.send(player, "admin-gui.chat-cancelled");
                if (session.onCancel() != null) {
                    session.onCancel().run();
                }
            } else {
                session.onInput().accept(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }
}
