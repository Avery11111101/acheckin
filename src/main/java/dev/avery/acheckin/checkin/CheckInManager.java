package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import dev.avery.acheckin.webhook.DiscordWebhookService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CheckInManager {
    private static final long MIN_ZERO_GRACE_BUFFER_MILLIS = 300_000L;

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DatabaseManager databaseManager;
    private final RewardManager rewardManager;
    private final DiscordWebhookService webhookService;
    private MakeupCardService makeupCardService;
    private final Set<UUID> inFlightPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PlayerCheckInData> cachedPlayerData = new ConcurrentHashMap<>();

    public void setMakeupCardService(MakeupCardService makeupCardService) {
        this.makeupCardService = makeupCardService;
    }

    public CheckInManager(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                          DatabaseManager databaseManager, RewardManager rewardManager, DiscordWebhookService webhookService) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.databaseManager = databaseManager;
        this.rewardManager = rewardManager;
        this.webhookService = webhookService;
    }

    public void updateCache(PlayerCheckInData data) {
        if (data != null && data.uuid() != null) {
            cachedPlayerData.put(data.uuid(), data);
        }
    }

    public void invalidateCache(UUID uuid) {
        if (uuid != null) {
            cachedPlayerData.remove(uuid);
        }
    }

    public PlayerCheckInData getCachedPlayerData(UUID uuid, String playerName) {
        if (uuid == null) return PlayerCheckInData.empty(new UUID(0L, 0L), playerName != null ? playerName : "");
        PlayerCheckInData cached = cachedPlayerData.get(uuid);
        if (cached != null) {
            return cached;
        }
        if (plugin != null && plugin.isEnabled() && playerName != null && !playerName.isBlank()) {
            databaseManager.loadPlayer(uuid, playerName).thenAccept(data -> {
                if (data != null) {
                    cachedPlayerData.putIfAbsent(uuid, data);
                }
            });
        }
        return PlayerCheckInData.empty(uuid, playerName != null ? playerName : "");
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

    public LocalDate getCurrentUtcDate() {
        return LocalDate.now(ZoneOffset.UTC);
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
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            long graceMillis = configManager.getGraceHours() > 0
                    ? configManager.getGraceHours() * 3600_000L
                    : MIN_ZERO_GRACE_BUFFER_MILLIS;
            long maxWindow = cooldownMillis + graceMillis;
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

        databaseManager.loadPlayer(uuid, name).whenComplete((data, loadEx) -> {
            if (loadEx != null || data == null) {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Aborted check-in due to database load failure for " + uuid
                        + (loadEx != null ? ": " + loadEx.getMessage() : ""));
                return;
            }
            if (!plugin.isEnabled()) {
                inFlightPlayers.remove(uuid);
                return;
            }
            PlayerCheckInData previousData = data;
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                if (!player.isOnline() || !plugin.isEnabled()) {
                    inFlightPlayers.remove(uuid);
                    return;
                }
                long checkNow = System.currentTimeMillis();
                if (!canCheckIn(data, checkNow)) {
                    inFlightPlayers.remove(uuid);
                    String remaining = getRemainingFormatted(data, checkNow);
                    messageManager.send(player, "checkin.already-checked", Map.of("%remaining%", remaining));
                    return;
                }

                int nextStreak = computeNextStreak(data, checkNow);
                int nextTotal = data.totalDays() + 1;
                PlayerCheckInData updated = new PlayerCheckInData(uuid, name, nextStreak, nextTotal, checkNow, data.makeupCards());
                LocalDate checkInDate = Instant.ofEpochMilli(checkNow).atZone(ZoneOffset.UTC).toLocalDate();

                databaseManager.savePlayer(updated)
                        .thenCompose(v -> databaseManager.recordCheckInHistory(uuid, checkInDate, false))
                        .whenComplete((ignored, saveEx) -> {
                    if (saveEx != null) {
                        inFlightPlayers.remove(uuid);
                        plugin.getLogger().severe("Aborted check-in reward grant due to database save failure for " + uuid + ": " + saveEx.getMessage());
                        return;
                    }
                    updateCache(updated);
                    if (!plugin.isEnabled()) {
                        rollbackOfflineCheckIn(uuid, name, previousData);
                        return;
                    }
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                        boolean rollbackAsync = false;
                        try {
                            if (!player.isOnline() || !plugin.isEnabled()) {
                                rollbackAsync = true;
                                rollbackOfflineCheckIn(uuid, name, previousData);
                                return;
                            }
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
                            if (!rollbackAsync) {
                                inFlightPlayers.remove(uuid);
                            }
                        }
                    });
                }).exceptionally(ex -> {
                    inFlightPlayers.remove(uuid);
                    plugin.getLogger().severe("Unexpected check-in save error for " + uuid + ": " + ex.getMessage());
                    return null;
                });
            });
        }).exceptionally(ex -> {
            inFlightPlayers.remove(uuid);
            plugin.getLogger().severe("Unexpected check-in load error for " + uuid + ": " + ex.getMessage());
            return null;
        });
    }

    private void rollbackOfflineCheckIn(UUID uuid, String playerName, PlayerCheckInData previousData) {
        databaseManager.savePlayer(previousData).whenComplete((v, rbEx) -> {
            inFlightPlayers.remove(uuid);
            if (rbEx != null) {
                plugin.getLogger().severe("Failed to rollback check-in for offline player " + playerName + " (" + uuid + "): " + rbEx.getMessage());
            } else {
                updateCache(previousData);
                plugin.getLogger().info("Rolled back check-in for offline player " + playerName + " (" + uuid + ").");
            }
        });
    }

    public void makeupCheckIn(Player target, String adminName, Runnable onDone, java.util.function.BiConsumer<Integer, Integer> onSuccess) {
        UUID uuid = target.getUniqueId();
        String targetName = target.getName();
        if (!inFlightPlayers.add(uuid)) {
            onDone.run();
            return;
        }
        databaseManager.loadPlayer(uuid, targetName).whenComplete((data, loadEx) -> {
            if (loadEx != null || data == null) {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Failed to load player data for makeup check-in (" + uuid + ")"
                        + (loadEx != null ? ": " + loadEx.getMessage() : ""));
                if (plugin.isEnabled()) {
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> onDone.run());
                }
                return;
            }
            long now = System.currentTimeMillis();
            PlayerCheckInData updated = computeMakeupData(data, targetName, now);
            int nextStreak = updated.streak();
            int nextTotal = updated.totalDays();

            databaseManager.savePlayer(updated).whenComplete((ignored, saveEx) -> {
                if (saveEx != null) {
                    inFlightPlayers.remove(uuid);
                    plugin.getLogger().severe("Failed to save makeup check-in data for " + uuid + ": " + saveEx.getMessage());
                    if (plugin.isEnabled()) {
                        Bukkit.getGlobalRegionScheduler().run(plugin, t -> onDone.run());
                    }
                    return;
                }
                updateCache(updated);
                if (!plugin.isEnabled()) {
                    inFlightPlayers.remove(uuid);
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
                                        "%player%", targetName,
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
            }).exceptionally(ex -> {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Unexpected error saving makeup check-in for " + uuid + ": " + ex.getMessage());
                return null;
            });
        }).exceptionally(ex -> {
            inFlightPlayers.remove(uuid);
            plugin.getLogger().severe("Unexpected error loading makeup check-in for " + uuid + ": " + ex.getMessage());
            return null;
        });
    }

    /**
     * 計算補簽後的玩家簽到資料：
     * - 若玩家今日（依當前模式）已簽到，保留原 lastCheckInEpoch 並累加連續與累積天數。
     * - 若玩家今日尚未簽到，不將 lastCheckInEpoch 設為 now（避免鎖死今日正常簽到），而是將其落在上一週期；
     *   同時檢查是否已斷簽超過單一補簽可銜接的範圍，防止已斷簽多日者沿用過期舊 streak 無限累加。
     */
    private PlayerCheckInData computeMakeupData(PlayerCheckInData data, String targetName, long nowMillis) {
        int nextTotal = data.totalDays() + 1;
        if (!canCheckIn(data, nowMillis)) {
            int nextStreak = Math.max(1, data.streak() + 1);
            long preservedEpoch = data.lastCheckInEpoch() > 0 ? data.lastCheckInEpoch() : nowMillis;
            return new PlayerCheckInData(data.uuid(), targetName, nextStreak, nextTotal, preservedEpoch, data.makeupCards());
        }

        int nextStreak;
        long nextEpoch;
        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            long graceMillis = configManager.getGraceHours() > 0
                    ? configManager.getGraceHours() * 3600_000L
                    : MIN_ZERO_GRACE_BUFFER_MILLIS;
            long maxWindow = cooldownMillis + graceMillis;
            // 僅當距離上次簽到未超過「一個完整週期 + 寬限視窗」時才允許接續舊 streak
            boolean bridgeable = data.lastCheckInEpoch() > 0 && (nowMillis - data.lastCheckInEpoch()) <= (maxWindow + cooldownMillis);
            nextStreak = bridgeable ? Math.max(1, data.streak() + 1) : 1;
            nextEpoch = Math.max(1L, nowMillis - cooldownMillis - 1000L);
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            long prevCycleStart = currentCycleStart - 86_400_000L;
            long twoDaysAgoStart = prevCycleStart - 86_400_000L;
            // 僅當上次簽到在前日週期或昨日週期內，單次補簽才能銜接舊 streak
            boolean bridgeable = data.lastCheckInEpoch() > 0 && data.lastCheckInEpoch() >= twoDaysAgoStart;
            nextStreak = bridgeable ? Math.max(1, data.streak() + 1) : 1;
            // 設定在昨日週期內（< currentCycleStart），保留今日正常簽到資格
            nextEpoch = Math.max(data.lastCheckInEpoch(), prevCycleStart + 1000L);
        }
        return new PlayerCheckInData(data.uuid(), targetName, nextStreak, nextTotal, nextEpoch, data.makeupCards());
    }

    /**
     * 玩家使用補簽卡對指定過去日期進行補簽（支援系統額度與實體卡片並行扣除、漸進消耗公式與連續天數接續）。
     */
    public void attemptPlayerMakeup(Player player, LocalDate targetDate, Runnable onFinished) {
        Runnable done = onFinished != null ? onFinished : () -> {};
        if (!configManager.isMakeupEnabled()) {
            messageManager.send(player, "makeup.disabled");
            done.run();
            return;
        }
        LocalDate today = getCurrentUtcDate();
        if (targetDate == null || !targetDate.isBefore(today)) {
            messageManager.send(player, "makeup.invalid-date");
            done.run();
            return;
        }
        int maxDays = configManager.getMaxMakeupDays();
        long daysAgo = ChronoUnit.DAYS.between(targetDate, today);
        if (maxDays > 0 && daysAgo > maxDays) {
            messageManager.send(player, "makeup.too-old", Map.of("%days%", String.valueOf(maxDays)));
            done.run();
            return;
        }
        if (makeupCardService == null) {
            done.run();
            return;
        }

        UUID uuid = player.getUniqueId();
        String name = player.getName();
        if (!inFlightPlayers.add(uuid)) {
            done.run();
            return;
        }

        databaseManager.loadPlayer(uuid, name).thenCombine(databaseManager.loadCheckInHistory(uuid), (data, history) -> {
            return new Object[]{data, history};
        }).whenComplete((pair, loadEx) -> {
            if (loadEx != null || pair == null || pair[0] == null) {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Aborted player makeup due to DB load failure for " + uuid
                        + (loadEx != null ? ": " + loadEx.getMessage() : ""));
                if (plugin.isEnabled()) {
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                        if (player.isOnline()) messageManager.send(player, "shop.db-error");
                        done.run();
                    });
                }
                return;
            }
            PlayerCheckInData data = (PlayerCheckInData) pair[0];
            @SuppressWarnings("unchecked")
            Map<LocalDate, Boolean> history = (Map<LocalDate, Boolean>) pair[1];

            if (!plugin.isEnabled()) {
                inFlightPlayers.remove(uuid);
                return;
            }
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                if (!player.isOnline() || !plugin.isEnabled()) {
                    inFlightPlayers.remove(uuid);
                    return;
                }
                if (isDateAlreadyCheckedIn(data, history, targetDate)) {
                    inFlightPlayers.remove(uuid);
                    messageManager.send(player, "makeup.already-checked", Map.of("%date%", targetDate.toString()));
                    done.run();
                    return;
                }

                Set<LocalDate> makeupDates = new HashSet<>();
                for (Map.Entry<LocalDate, Boolean> entry : history.entrySet()) {
                    if (Boolean.TRUE.equals(entry.getValue())) {
                        makeupDates.add(entry.getKey());
                    }
                }
                int consecutiveMakeup = MakeupCardService.countAdjacentMakeupDays(makeupDates, targetDate);
                int cost = MakeupCardService.computeMakeupCost(
                        configManager.getMakeupCostFormula(), consecutiveMakeup, data.streak(), data.totalDays()
                );

                int invCards = makeupCardService.countInventoryCards(player);
                String storageMode = configManager.getMakeupStorageMode();
                MakeupCardService.ConsumptionPlan plan = MakeupCardService.planConsumption(
                        storageMode, data.makeupCards(), invCards, cost
                );
                if (plan == null) {
                    inFlightPlayers.remove(uuid);
                    int available = switch (storageMode) {
                        case "SYSTEM" -> data.makeupCards();
                        case "ITEM" -> invCards;
                        default -> data.makeupCards() + invCards;
                    };
                    messageManager.send(player, "makeup.insufficient-cards", Map.of(
                            "%cost%", String.valueOf(cost),
                            "%available%", String.valueOf(available)
                    ));
                    done.run();
                    return;
                }

                if (plan.fromInventory() > 0) {
                    int removed = makeupCardService.removeInventoryCards(player, plan.fromInventory());
                    if (removed < plan.fromInventory()) {
                        if (removed > 0) {
                            makeupCardService.givePhysicalCards(player, removed);
                        }
                        inFlightPlayers.remove(uuid);
                        messageManager.send(player, "makeup.insufficient-cards", Map.of(
                                "%cost%", String.valueOf(cost),
                                "%available%", String.valueOf(data.makeupCards() + removed)
                        ));
                        done.run();
                        return;
                    }
                }

                long nowMillis = System.currentTimeMillis();
                int newSystemCards = Math.max(0, data.makeupCards() - plan.fromSystem());
                PlayerCheckInData updated = computeDateMakeupData(data, name, targetDate, today, history, newSystemCards, nowMillis);

                databaseManager.recordCheckInHistory(uuid, targetDate, true)
                        .thenCompose(inserted -> databaseManager.savePlayer(updated))
                        .whenComplete((ignored, saveEx) -> {
                            if (saveEx != null) {
                                databaseManager.deleteCheckInHistoryDate(uuid, targetDate);
                                inFlightPlayers.remove(uuid);
                                plugin.getLogger().severe("Failed to save player makeup for " + uuid + ": " + saveEx.getMessage());
                                if (plugin.isEnabled()) {
                                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                                        if (player.isOnline()) {
                                            if (plan.fromInventory() > 0) {
                                                makeupCardService.givePhysicalCards(player, plan.fromInventory());
                                            }
                                            messageManager.send(player, "shop.db-error");
                                        }
                                        done.run();
                                    });
                                }
                                return;
                            }
                            updateCache(updated);
                            if (!plugin.isEnabled()) {
                                inFlightPlayers.remove(uuid);
                                return;
                            }
                            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                                try {
                                    if (player.isOnline()) {
                                        messageManager.send(player, "makeup.success", Map.of(
                                                "%date%", targetDate.toString(),
                                                "%cost%", String.valueOf(cost),
                                                "%streak%", String.valueOf(updated.streak()),
                                                "%total%", String.valueOf(updated.totalDays())
                                        ));
                                        if (configManager.isMakeupGrantRewards()) {
                                            rewardManager.grantRewards(player, updated.streak(), updated.totalDays());
                                        }
                                        webhookService.sendLocalizedEvent(
                                                "check-in",
                                                "discord.player-makeup",
                                                0xFFAA00,
                                                Map.of(
                                                        "%player%", name,
                                                        "%date%", targetDate.toString(),
                                                        "%cost%", String.valueOf(cost),
                                                        "%streak%", String.valueOf(updated.streak()),
                                                        "%total%", String.valueOf(updated.totalDays())
                                                )
                                        );
                                    }
                                    done.run();
                                } finally {
                                    inFlightPlayers.remove(uuid);
                                }
                            });
                        });
            });
        }).exceptionally(ex -> {
            inFlightPlayers.remove(uuid);
            plugin.getLogger().severe("Unexpected error in attemptPlayerMakeup for " + uuid + ": " + ex.getMessage());
            return null;
        });
    }

    /**
     * 判斷指定日期是否已在歷史紀錄或既有連續區間內簽到過。
     */
    public static boolean isDateAlreadyCheckedIn(PlayerCheckInData data, Map<LocalDate, Boolean> history, LocalDate targetDate) {
        if (history != null && history.containsKey(targetDate)) {
            return true;
        }
        if (data != null && data.lastCheckInEpoch() > 0 && data.streak() > 0) {
            LocalDate lastDate = Instant.ofEpochMilli(data.lastCheckInEpoch()).atZone(ZoneOffset.UTC).toLocalDate();
            LocalDate streakStart = lastDate.minusDays(data.streak() - 1L);
            return !targetDate.isBefore(streakStart) && !targetDate.isAfter(lastDate);
        }
        return false;
    }

    /**
     * 計算指定日期補簽後的玩家簽到資料（重算連續天數、累積天數與不鎖死今日簽到的 lastCheckInEpoch）。
     */
    public static PlayerCheckInData computeDateMakeupData(
            PlayerCheckInData data,
            String playerName,
            LocalDate targetDate,
            LocalDate today,
            Map<LocalDate, Boolean> existingHistory,
            int newSystemCards,
            long nowMillis
    ) {
        Set<LocalDate> allDates = new HashSet<>();
        if (existingHistory != null) {
            allDates.addAll(existingHistory.keySet());
        }
        LocalDate existingLastDate = null;
        if (data.lastCheckInEpoch() > 0) {
            existingLastDate = Instant.ofEpochMilli(data.lastCheckInEpoch()).atZone(ZoneOffset.UTC).toLocalDate();
            if (data.streak() > 0) {
                for (int i = 0; i < data.streak(); i++) {
                    allDates.add(existingLastDate.minusDays(i));
                }
            } else {
                allDates.add(existingLastDate);
            }
        }
        allDates.add(targetDate);

        int nextStreak;
        if (allDates.contains(today)) {
            nextStreak = countBackwardStreak(allDates, today);
        } else if (allDates.contains(today.minusDays(1))) {
            nextStreak = countBackwardStreak(allDates, today.minusDays(1));
        } else {
            // 今日與昨日皆未簽到：計算包含 targetDate 的連續區段長度，並取與舊 streak 較合理值
            int segmentLen = countContiguousSegment(allDates, targetDate);
            nextStreak = Math.max(segmentLen, 1);
        }

        int nextTotal = data.totalDays() + 1;
        long nextEpoch = data.lastCheckInEpoch();
        if (existingLastDate == null || targetDate.isAfter(existingLastDate)) {
            // 設為目標日期 UTC 12:00，確保早於今日週期起點（不鎖死今日簽到），且若為昨日則能無縫銜接今日
            long targetNoon = targetDate.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
            nextEpoch = Math.min(targetNoon, Math.max(1L, nowMillis - 1000L));
        }
        return new PlayerCheckInData(data.uuid(), playerName, nextStreak, nextTotal, nextEpoch, Math.max(0, newSystemCards));
    }

    private static int countBackwardStreak(Set<LocalDate> dates, LocalDate anchor) {
        int count = 0;
        LocalDate cursor = anchor;
        while (dates.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        return count;
    }

    private static int countContiguousSegment(Set<LocalDate> dates, LocalDate pivot) {
        if (!dates.contains(pivot)) return 0;
        int count = 1;
        LocalDate cursor = pivot.minusDays(1);
        while (dates.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        cursor = pivot.plusDays(1);
        while (dates.contains(cursor)) {
            count++;
            cursor = cursor.plusDays(1);
        }
        return count;
    }

    public void resetPlayer(UUID uuid, String targetName, String adminName, Runnable onDone) {
        if (!inFlightPlayers.add(uuid)) {
            plugin.getLogger().warning("Skipped resetPlayer for " + targetName + " (" + uuid + ") because another check-in operation is in flight.");
            return;
        }
        databaseManager.resetPlayer(uuid).whenComplete((ignored, ex) -> {
            if (ex != null) {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Failed to reset player check-in data for " + uuid + ": " + ex.getMessage());
                return;
            }
            updateCache(PlayerCheckInData.empty(uuid, targetName));
            if (!plugin.isEnabled()) {
                inFlightPlayers.remove(uuid);
                return;
            }
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                try {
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
                } finally {
                    inFlightPlayers.remove(uuid);
                }
            });
        }).exceptionally(ex -> {
            inFlightPlayers.remove(uuid);
            plugin.getLogger().severe("Unexpected error resetting player " + uuid + ": " + ex.getMessage());
            return null;
        });
    }

    public void resetCooldown(Player target, String adminName, Runnable onDone) {
        UUID uuid = target.getUniqueId();
        String targetName = target.getName();
        if (!inFlightPlayers.add(uuid)) {
            plugin.getLogger().warning("Skipped resetCooldown for " + targetName + " (" + uuid + ") because another check-in operation is in flight.");
            return;
        }
        databaseManager.loadPlayer(uuid, targetName).whenComplete((data, loadEx) -> {
            if (loadEx != null || data == null) {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Failed to load player data for resetCooldown (" + uuid + ")"
                        + (loadEx != null ? ": " + loadEx.getMessage() : ""));
                return;
            }
            long now = System.currentTimeMillis();
            long adjustedEpoch = computeResetCooldownEpoch(data, now);
            PlayerCheckInData updated = new PlayerCheckInData(
                    uuid,
                    targetName,
                    data.streak(),
                    data.totalDays(),
                    adjustedEpoch
            );
            databaseManager.savePlayer(updated).whenComplete((ignored, saveEx) -> {
                if (saveEx != null) {
                    inFlightPlayers.remove(uuid);
                    plugin.getLogger().severe("Failed to save resetCooldown data for " + uuid + ": " + saveEx.getMessage());
                    return;
                }
                updateCache(updated);
                if (!plugin.isEnabled()) {
                    inFlightPlayers.remove(uuid);
                    return;
                }
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    try {
                        webhookService.sendLocalizedEvent(
                                "admin-action",
                                "discord.admin-reset-cooldown",
                                0x55FF55,
                                Map.of(
                                        "%admin%", adminName,
                                        "%player%", targetName,
                                        "%streak%", String.valueOf(data.streak()),
                                        "%total%", String.valueOf(data.totalDays())
                                )
                        );
                        onDone.run();
                    } finally {
                        inFlightPlayers.remove(uuid);
                    }
                });
            }).exceptionally(ex -> {
                inFlightPlayers.remove(uuid);
                plugin.getLogger().severe("Unexpected error saving resetCooldown for " + uuid + ": " + ex.getMessage());
                return null;
            });
        }).exceptionally(ex -> {
            inFlightPlayers.remove(uuid);
            plugin.getLogger().severe("Unexpected error loading resetCooldown for " + uuid + ": " + ex.getMessage());
            return null;
        });
    }

    private long computeResetCooldownEpoch(PlayerCheckInData data, long nowMillis) {
        if (data.lastCheckInEpoch() <= 0 && data.streak() <= 0) {
            return 0L;
        }
        // 若玩家目前原本已可簽到（包含已斷簽多日），保留原時間戳以避免意外復活過期 streak
        if (canCheckIn(data, nowMillis)) {
            return data.lastCheckInEpoch();
        }
        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            // 預留 1 秒偏移讓玩家可立即簽到；當 graceHours == 0 時由 computeNextStreak 提供 5 分鐘緩衝避免慢 1 毫秒斷簽
            return Math.max(1L, nowMillis - cooldownMillis - 1000L);
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            return Math.max(1L, currentCycleStart - 1000L);
        }
    }

    /**
     * 向指定線上玩家顯示今日簽到或今日節日全幅 Title 提示。
     */
    public void showTodayCheckInTitle(Player player, String holidayNameOrNull) {
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean isHoliday = holidayNameOrNull != null && !holidayNameOrNull.isBlank();
        String titleKey = isHoliday ? "holiday.today-title" : "checkin.today-title";
        String subtitleKey = isHoliday ? "holiday.today-subtitle" : "checkin.today-subtitle";
        Map<String, String> placeholders = isHoliday ? Map.of("%holiday%", holidayNameOrNull) : Map.of();

        Component title = messageManager.get(titleKey, placeholders);
        Component subtitle = messageManager.get(subtitleKey, placeholders);
        player.showTitle(Title.title(
                title,
                subtitle,
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofMillis(500))
        ));
    }

    /**
     * 在主執行緒遍歷線上擁有 acheckin.use 權限的玩家，非同步查詢後對今日尚未簽到者顯示全幅 Title 提示。
     */
    public void broadcastTodayCheckInTitle(String holidayNameOrNull) {
        if (!configManager.isCheckInEnabled() || !plugin.isEnabled()) {
            return;
        }
        Runnable scanTask = () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!player.hasPermission("acheckin.use")) continue;
                UUID uuid = player.getUniqueId();
                databaseManager.loadPlayer(uuid, player.getName())
                        .thenAccept(data -> {
                            if (!plugin.isEnabled()) return;
                            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                                if (!player.isOnline()) return;
                                if (canCheckIn(data, System.currentTimeMillis())) {
                                    showTodayCheckInTitle(player, holidayNameOrNull);
                                }
                            });
                        })
                        .exceptionally(ex -> {
                            plugin.getLogger().warning("Failed to check status for check-in title broadcast (" + player.getName() + "): " + ex.getMessage());
                            return null;
                        });
            }
        };
        if (Bukkit.isPrimaryThread()) {
            scanTask.run();
        } else {
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> scanTask.run());
        }
    }
}
