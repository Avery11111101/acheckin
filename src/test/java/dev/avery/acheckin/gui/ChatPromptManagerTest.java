package dev.avery.acheckin.gui;

import dev.avery.acheckin.i18n.MessageManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ChatPromptManagerTest {

    @Test
    void promptSessionDeclaresLowestAndHighestHandlersForBothChatEvents() {
        List<EventPriority> asyncChatPriorities = new ArrayList<>();
        List<EventPriority> legacyChatPriorities = new ArrayList<>();

        for (Method method : ChatPromptManager.PromptSession.class.getDeclaredMethods()) {
            EventHandler handler = method.getAnnotation(EventHandler.class);
            if (handler == null || method.getParameterCount() != 1) continue;
            Class<?> paramType = method.getParameterTypes()[0];
            if (paramType == AsyncChatEvent.class) {
                asyncChatPriorities.add(handler.priority());
            } else if (paramType == AsyncPlayerChatEvent.class) {
                legacyChatPriorities.add(handler.priority());
            }
        }

        assertTrue(asyncChatPriorities.containsAll(List.of(EventPriority.LOWEST, EventPriority.HIGHEST)));
        assertTrue(legacyChatPriorities.containsAll(List.of(EventPriority.LOWEST, EventPriority.HIGHEST)));
    }

    @Test
    @SuppressWarnings("deprecation")
    void dualEventsCancelClearRecipientsRunCallbackOnceAndUnregisterNextTick() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        MessageManager messageManager = mock(MessageManager.class);

        UUID targetUuid = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(targetUuid);
        when(player.isOnline()).thenReturn(true);
        when(player.hasPermission("acheckin.admin")).thenReturn(true);
        when(player.getItemOnCursor()).thenReturn(null);

        UUID otherUuid = UUID.randomUUID();
        Player otherPlayer = mock(Player.class);
        when(otherPlayer.getUniqueId()).thenReturn(otherUuid);

        PluginManager pluginManager = mock(PluginManager.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        BukkitTask timeoutTask = mock(BukkitTask.class);
        List<Runnable> nextTickTasks = new ArrayList<>();

        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenReturn(timeoutTask);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(inv -> {
            nextTickTasks.add(inv.getArgument(1));
            return mock(BukkitTask.class);
        });

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<HandlerList> handlerList = mockStatic(HandlerList.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            ChatPromptManager manager = new ChatPromptManager(plugin, messageManager);
            AtomicInteger callbackCount = new AtomicInteger(0);
            List<String> receivedInputs = new ArrayList<>();

            manager.prompt(player, "enter value", input -> {
                callbackCount.incrementAndGet();
                receivedInputs.add(input);
            }, null);

            ArgumentCaptor<Listener> listenerCaptor = ArgumentCaptor.forClass(Listener.class);
            verify(pluginManager).registerEvents(listenerCaptor.capture(), eq(plugin));
            ChatPromptManager.PromptSession session = assertInstanceOf(
                    ChatPromptManager.PromptSession.class, listenerCaptor.getValue()
            );

            // 非目標玩家事件不可被攔截或清空
            Set<Audience> otherViewers = new HashSet<>(Set.of(mock(Audience.class)));
            AsyncChatEvent otherAsyncChat = mock(AsyncChatEvent.class);
            when(otherAsyncChat.getPlayer()).thenReturn(otherPlayer);
            when(otherAsyncChat.viewers()).thenReturn(otherViewers);
            session.onAsyncChatLowest(otherAsyncChat);
            session.onAsyncChatHighest(otherAsyncChat);
            verify(otherAsyncChat, never()).setCancelled(true);
            assertEquals(1, otherViewers.size());

            // 目標玩家同時觸發 AsyncChatEvent 與 AsyncPlayerChatEvent（LOWEST + HIGHEST）
            Set<Audience> paperViewers = new HashSet<>(Set.of(mock(Audience.class)));
            AsyncChatEvent paperEvent = mock(AsyncChatEvent.class);
            when(paperEvent.getPlayer()).thenReturn(player);
            when(paperEvent.viewers()).thenReturn(paperViewers);
            when(paperEvent.message()).thenReturn(Component.text(" 42 "));

            Set<Player> bukkitRecipients = new HashSet<>(Set.of(otherPlayer));
            AsyncPlayerChatEvent bukkitEvent = mock(AsyncPlayerChatEvent.class);
            when(bukkitEvent.getPlayer()).thenReturn(player);
            when(bukkitEvent.getRecipients()).thenReturn(bukkitRecipients);
            when(bukkitEvent.getMessage()).thenReturn(" 42 ");

            session.onAsyncChatLowest(paperEvent);
            session.onAsyncPlayerChatLowest(bukkitEvent);
            session.onAsyncChatHighest(paperEvent);
            session.onAsyncPlayerChatHighest(bukkitEvent);

            verify(paperEvent, times(2)).setCancelled(true);
            verify(bukkitEvent, times(2)).setCancelled(true);
            assertTrue(paperViewers.isEmpty());
            assertTrue(bukkitRecipients.isEmpty());

            // 事件觸發當下不可立刻呼叫 HandlerList.unregisterAll
            handlerList.verify(() -> HandlerList.unregisterAll(any(Listener.class)), never());
            verify(timeoutTask).cancel();

            // 模擬主執行緒下一個 tick 執行排隊任務
            for (Runnable task : new ArrayList<>(nextTickTasks)) {
                task.run();
            }

            handlerList.verify(() -> HandlerList.unregisterAll(session), times(1));
            assertEquals(1, callbackCount.get());
            assertEquals(List.of("42"), receivedInputs);
        }
    }

    @Test
    void timeoutCleansUpSessionAndSchedulesUnregister() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        MessageManager messageManager = mock(MessageManager.class);

        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getItemOnCursor()).thenReturn(null);

        PluginManager pluginManager = mock(PluginManager.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        List<Runnable> delayedTasks = new ArrayList<>();
        List<Runnable> nextTickTasks = new ArrayList<>();

        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), eq(ChatPromptManager.DEFAULT_TIMEOUT_TICKS)))
                .thenAnswer(inv -> {
                    delayedTasks.add(inv.getArgument(1));
                    return mock(BukkitTask.class);
                });
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(inv -> {
            nextTickTasks.add(inv.getArgument(1));
            return mock(BukkitTask.class);
        });

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<HandlerList> handlerList = mockStatic(HandlerList.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            ChatPromptManager manager = new ChatPromptManager(plugin, messageManager);
            AtomicInteger cancelCount = new AtomicInteger(0);
            manager.prompt(player, "enter value", input -> fail("Should not accept input after timeout"), cancelCount::incrementAndGet);

            assertEquals(1, delayedTasks.size());
            delayedTasks.get(0).run();

            verify(messageManager).send(player, "admin-gui.chat-timeout");
            assertEquals(1, cancelCount.get());

            for (Runnable task : nextTickTasks) {
                task.run();
            }
            handlerList.verify(() -> HandlerList.unregisterAll(any(Listener.class)), times(1));
        }
    }
}
