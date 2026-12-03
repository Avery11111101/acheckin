package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CheckInManager {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DatabaseManager databaseManager;
    private final RewardManager rewardManager;
    private final DiscordWebhookService webhookService;
    private final Set<UUID> inFlightPlayers = ConcurrentHashMap.newKeySet();

    public CheckInManager(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                          DatabaseManager databaseManager, RewardManager rewardManager, DiscordWebhookService webhookService) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.databaseManager = databaseManager;
        this.rewardManager = rewardManager;
        this.webhookService = webhookService;
    }

    public boolean canCheckIn(PlayerCheckInData data, long nowMillis) {
        if (data.lastCheckInEpoch() <= 0) return true;

        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            return (nowMillis - data.lastCheckInEpoch()) >= cooldownMillis;
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            return data.lastCheckInEpoch() < currentCycleStart;
        }
    }

    public String getRemainingFormatted(PlayerCheckInData data, long nowMillis) {
        long nextUnlockMillis;
        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            nextUnlockMillis = data.lastCheckInEpoch() + (configManager.getCooldownHours() * 3600_000L);
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            nextUnlockMillis = currentCycleStart + 86_400_000L;
        }
        long diff = Math.max(0L, nextUnlockMillis - nowMillis);
        Duration d = Duration.ofMillis(diff);
        long hours = d.toHours();
        long mins = d.toMinutesPart();
        long secs = d.toSecondsPart();
        return String.format("%02dh %02dm %02ds", hours, mins, secs);
    }

    private long getCurrentUtcCycleStartMillis(long nowMillis) {
        LocalTime resetTime = configManager.getUtcResetTime();
        ZonedDateTime nowUtc = Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC);
        ZonedDateTime todayReset = nowUtc.toLocalDate().atTime(resetTime).atZone(ZoneOffset.UTC);
        if (nowUtc.isBefore(todayReset)) {
            todayReset = todayReset.minusDays(1);
        }
        return todayReset.toInstant().toEpochMilli();
    }

    private int computeNextStreak(PlayerCheckInData data, long nowMillis) {
        if (data.lastCheckInEpoch() <= 0) return 1;

        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long maxWindow = (configManager.getCooldownHours() + configManager.getGraceHours()) * 3600_000L;
            return (nowMillis - data.lastCheckInEpoch()) <= maxWindow ? data.streak() + 1 : 1;
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            long prevCycleStart = currentCycleStart - 86_400_000L;
            return data.lastCheckInEpoch() >= prevCycleStart ? data.streak() + 1 : 1;
        }
    }

    public void attemptCheckIn(Player player) {
        if (!configManager.isCheckInEnabled()) {
            messageManager.send(player, "checkin.disabled");
            return;
        }

        UUID uuid = player.getUniqueId();
        if (!inFlightPlayers.add(uuid)) {
            return;
        }

        String name = player.getName();
        long now = System.currentTimeMillis();

        databaseManager.loadPlayer(uuid, name).whenComplete((data, loadEx) -> {
            if (loadEx != null || data == null) {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Aborted check-in due to database load failure for " + uuid);
                return;
            }
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                if (!player.isOnline()) {
                    inFlightPlayers.remove(uuid);
                    return;
                }
                if (!canCheckIn(data, now)) {
                    inFlightPlayers.remove(uuid);
                    String remaining = getRemainingFormatted(data, now);
                    messageManager.send(player, "checkin.already-checked", Map.of("%remaining%", remaining));
                    return;
                }

                int nextStreak = computeNextStreak(data, now);
                int nextTotal = data.totalDays() + 1;
                PlayerCheckInData updated = new PlayerCheckInData(uuid, name, nextStreak, nextTotal, now);

                databaseManager.savePlayer(updated).whenComplete((ignored, saveEx) -> {
                    if (saveEx != null) {
                        inFlightPlayers.remove(uuid);
                        plugin.getLogger().severe("Aborted check-in reward grant due to database save failure for " + uuid);
                        return;
                    }
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                        try {
                            if (!player.isOnline()) return;
                            messageManager.send(player, "checkin.success", Map.of(
                                    "%streak%", String.valueOf(nextStreak),
                                    "%total%", String.valueOf(nextTotal)
                            ));
                            rewardManager.grantRewards(player, nextStreak, nextTotal);
                            webhookService.sendLocalizedEvent(
                                    "check-in",
                                    "discord.check-in",
                                    0x00AAFF,
                                    Map.of(
                                            "%player%", name,
                                            "%streak%", String.valueOf(nextStreak),
                                            "%total%", String.valueOf(nextTotal)
                                    )
                            );
                        } finally {
                            inFlightPlayers.remove(uuid);
                        }
                    });
                });
            });
        });
    }

    public void makeupCheckIn(Player target, String adminName, Runnable onDone, java.util.function.BiConsumer<Integer, Integer> onSuccess) {
        UUID uuid = target.getUniqueId();
        if (!inFlightPlayers.add(uuid)) {
            onDone.run();
            return;
        }
        long now = System.currentTimeMillis();
        databaseManager.loadPlayer(uuid, target.getName()).whenComplete((data, loadEx) -> {
            if (loadEx != null || data == null) {
                inFlightPlayers.remove(uuid);
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> onDone.run());
                return;
            }
            int nextStreak = data.streak() + 1;
            int nextTotal = data.totalDays() + 1;
            PlayerCheckInData updated = new PlayerCheckInData(uuid, target.getName(), nextStreak, nextTotal, now);
            databaseManager.savePlayer(updated).whenComplete((ignored, saveEx) -> {
                if (saveEx != null) {
                    inFlightPlayers.remove(uuid);
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> onDone.run());
                    return;
                }
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    try {
                        if (target.isOnline()) {
                            rewardManager.grantRewards(target, nextStreak, nextTotal);
                        }
                        webhookService.sendLocalizedEvent(
                                "admin-action",
                                "discord.admin-makeup",
                                0xFFAA00,
                                Map.of(
                                        "%admin%", adminName,
                                        "%player%", target.getName(),
                                        "%streak%", String.valueOf(nextStreak),
                                        "%total%", String.valueOf(nextTotal)
                                )
                        );
                        onSuccess.accept(nextStreak, nextTotal);
                        onDone.run();
                    } finally {
                        inFlightPlayers.remove(uuid);
                    }
                });
            });
        });
    }

    public void resetPlayer(UUID uuid, String targetName, String adminName, Runnable onDone) {
        databaseManager.resetPlayer(uuid).thenRun(() ->
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    webhookService.sendLocalizedEvent(
                            "admin-action",
                            "discord.admin-reset",
                            0xFF5555,
                            Map.of(
                                    "%admin%", adminName,
                                    "%player%", targetName
                            )
                    );
                    onDone.run();
                })
        );
    }

    public void resetCooldown(Player target, String adminName, Runnable onDone) {
        long now = System.currentTimeMillis();
        databaseManager.loadPlayer(target.getUniqueId(), target.getName()).thenAccept(data -> {
            long adjustedEpoch = computeResetCooldownEpoch(data, now);
            PlayerCheckInData updated = new PlayerCheckInData(
                    target.getUniqueId(),
                    target.getName(),
                    data.streak(),
                    data.totalDays(),
                    adjustedEpoch
            );
            databaseManager.savePlayer(updated).thenRun(() ->
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                        webhookService.sendLocalizedEvent(
                                "admin-action",
                                "discord.admin-reset-cooldown",
                                0x55FF55,
                                Map.of(
                                        "%admin%", adminName,
                                        "%player%", target.getName(),
                                        "%streak%", String.valueOf(data.streak()),
                                        "%total%", String.valueOf(data.totalDays())
                                )
                        );
                        onDone.run();
                    })
            );
        });
    }

    private long computeResetCooldownEpoch(PlayerCheckInData data, long nowMillis) {
        if (data.lastCheckInEpoch() <= 0 && data.streak() <= 0) {
            return 0L;
        }
        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            long extraOffset = configManager.getGraceHours() > 0 ? 1000L : 0L;
            return Math.max(1L, nowMillis - cooldownMillis - extraOffset);
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            return Math.max(1L, currentCycleStart - 1000L);
        }
    }
}
