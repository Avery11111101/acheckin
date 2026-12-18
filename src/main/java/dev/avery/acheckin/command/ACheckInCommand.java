package dev.avery.acheckin.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.checkin.MakeupCardService;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.admin.AdminPanelCoordinator;
import dev.avery.acheckin.gui.shop.PackShopMenu;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.DrawAnimationMode;
import dev.avery.acheckin.pack.PackDrawAnimationMenu;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.RandomPack;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.storage.PlayerCheckInData;
import dev.avery.acheckin.updater.GitHubUpdater;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.MessageComponentSerializer;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public class ACheckInCommand {
    private static final long MIN_ZERO_GRACE_BUFFER_MILLIS = 300_000L;
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final MessageManager messageManager;
    private final DatabaseManager databaseManager;
    private final CheckInManager checkInManager;
    private final PackManager packManager;
    private final GitHubUpdater updater;
    private final HolidayManager holidayManager;
    private final EconomyService economyService;
    private final AdminPanelCoordinator adminPanel;
    private final PackShopMenu packShopMenu;
    private final PackDrawAnimationMenu drawAnimationMenu;
    private volatile MakeupCardService makeupCardService;
    private volatile Consumer<Player> calendarOpener;

    public void setMakeupCardService(MakeupCardService makeupCardService) {
        this.makeupCardService = makeupCardService;
    }

    public ACheckInCommand(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                           DatabaseManager databaseManager, CheckInManager checkInManager,
                           PackManager packManager, GitHubUpdater updater,
                           HolidayManager holidayManager, EconomyService economyService,
                           AdminPanelCoordinator adminPanel, PackShopMenu packShopMenu,
                           PackDrawAnimationMenu drawAnimationMenu) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.messageManager = messageManager;
        this.databaseManager = databaseManager;
        this.checkInManager = checkInManager;
        this.packManager = packManager;
        this.updater = updater;
        this.holidayManager = holidayManager;
        this.economyService = economyService;
        this.adminPanel = adminPanel;
        this.packShopMenu = packShopMenu;
        this.drawAnimationMenu = drawAnimationMenu;
    }

    /**
     * 預留簽到日曆介面開啟入口，供 GUI 模組掛載。
     */
    public void setCalendarOpener(Consumer<Player> calendarOpener) {
        this.calendarOpener = calendarOpener;
    }

    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("acheckin")
                .requires(src -> src.getSender().hasPermission("acheckin.use") || src.getSender().hasPermission("acheckin.admin"))
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        checkInManager.attemptCheckIn(player);
                    } else {
                        messageManager.send(ctx.getSource().getSender(), "admin.usage");
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("status").executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        messageManager.send(ctx.getSource().getSender(), "admin.console-player-only");
                        return Command.SINGLE_SUCCESS;
                    }
                    sendStatus(player);
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("calendar").executes(ctx -> {
                    handleCalendarCommand(ctx.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("menu").executes(ctx -> {
                    handleCalendarCommand(ctx.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("makeup")
                        .executes(ctx -> {
                            handleCalendarCommand(ctx.getSource().getSender());
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("deposit")
                                .executes(ctx -> {
                                    handlePlayerMakeupDeposit(ctx.getSource().getSender(), "all");
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("amount", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            for (String opt : new String[]{"all", "1", "5", "10"}) {
                                                if (opt.startsWith(builder.getRemainingLowerCase())) {
                                                    builder.suggest(opt);
                                                }
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(ctx -> {
                                            handlePlayerMakeupDeposit(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "amount"));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.argument("date", StringArgumentType.word())
                                .executes(ctx -> {
                                    handlePlayerMakeupDate(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "date"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("animation")
                        .executes(ctx -> {
                            handleAnimationCommand(ctx.getSource().getSender(), null);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("mode", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    String prefix = builder.getRemainingLowerCase();
                                    for (String option : new String[]{"pseudo", "true", "default"}) {
                                        if (option.startsWith(prefix)) {
                                            builder.suggest(option);
                                        }
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> {
                                    handleAnimationCommand(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "mode"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("shop")
                        .requires(src -> src.getSender().hasPermission("acheckin.shop") || src.getSender().hasPermission("acheckin.admin"))
                        .executes(ctx -> {
                            CommandSender sender = ctx.getSource().getSender();
                            if (!sender.hasPermission("acheckin.shop") && !sender.hasPermission("acheckin.admin")) {
                                messageManager.send(sender, "admin.no-permission");
                                return Command.SINGLE_SUCCESS;
                            }
                            if (sender instanceof Player player) {
                                packShopMenu.open(player, 0);
                            } else {
                                messageManager.send(sender, "admin.console-player-only");
                            }
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("preview")
                        .requires(src -> src.getSender().hasPermission("acheckin.preview") || src.getSender().hasPermission("acheckin.admin"))
                        .then(Commands.argument("pack", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestPackIds(builder))
                                .executes(ctx -> {
                                    CommandSender sender = ctx.getSource().getSender();
                                    if (!sender.hasPermission("acheckin.preview") && !sender.hasPermission("acheckin.admin")) {
                                        messageManager.send(sender, "admin.no-permission");
                                        return Command.SINGLE_SUCCESS;
                                    }
                                    if (sender instanceof Player player) {
                                        String packId = StringArgumentType.getString(ctx, "pack");
                                        packManager.openPreview(player, packId);
                                    } else {
                                        messageManager.send(sender, "admin.console-player-only");
                                    }
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("update")
                        .requires(src -> src.getSender().hasPermission("acheckin.admin"))
                        .executes(ctx -> {
                            runUpdate(ctx.getSource().getSender(), null);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("check")
                                .executes(ctx -> {
                                    runUpdateCheck(ctx.getSource().getSender(), "latest");
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("channel", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestReleaseChannels(builder))
                                        .executes(ctx -> {
                                            runUpdateCheck(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "channel"));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.argument("tag", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestUpdateTargets(builder))
                                .executes(ctx -> {
                                    String tag = StringArgumentType.getString(ctx, "tag");
                                    if ("check".equalsIgnoreCase(tag)) {
                                        runUpdateCheck(ctx.getSource().getSender(), "latest");
                                    } else {
                                        runUpdate(ctx.getSource().getSender(), tag);
                                    }
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("admin")
                        .requires(src -> src.getSender().hasPermission("acheckin.admin"))
                        .executes(ctx -> {
                            messageManager.send(ctx.getSource().getSender(), "admin.usage");
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("reload").executes(ctx -> {
                            configManager.reloadAll();
                            messageManager.reload();
                            packManager.reload();
                            holidayManager.reload();
                            economyService.hook();
                            messageManager.send(ctx.getSource().getSender(), "admin.reloaded");
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("edit").executes(ctx -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                adminPanel.openMain(player);
                            } else {
                                messageManager.send(ctx.getSource().getSender(), "admin.console-player-only");
                            }
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("gui").executes(ctx -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                adminPanel.openMain(player);
                            } else {
                                messageManager.send(ctx.getSource().getSender(), "admin.console-player-only");
                            }
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("makeup")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            handleAdminMakeup(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "player"));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("makeupcard")
                                .then(Commands.literal("give")
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10000))
                                                        .executes(ctx -> {
                                                            handleAdminMakeupCardGive(
                                                                    ctx.getSource().getSender(),
                                                                    StringArgumentType.getString(ctx, "player"),
                                                                    IntegerArgumentType.getInteger(ctx, "amount"),
                                                                    "auto"
                                                            );
                                                            return Command.SINGLE_SUCCESS;
                                                        })
                                                        .then(Commands.argument("type", StringArgumentType.word())
                                                                .suggests((ctx, builder) -> suggestMakeupCardTypes(builder))
                                                                .executes(ctx -> {
                                                                    handleAdminMakeupCardGive(
                                                                            ctx.getSource().getSender(),
                                                                            StringArgumentType.getString(ctx, "player"),
                                                                            IntegerArgumentType.getInteger(ctx, "amount"),
                                                                            StringArgumentType.getString(ctx, "type")
                                                                    );
                                                                    return Command.SINGLE_SUCCESS;
                                                                })))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10000))
                                                        .executes(ctx -> {
                                                            handleAdminMakeupCardRemove(
                                                                    ctx.getSource().getSender(),
                                                                    StringArgumentType.getString(ctx, "player"),
                                                                    IntegerArgumentType.getInteger(ctx, "amount"),
                                                                    "auto"
                                                            );
                                                            return Command.SINGLE_SUCCESS;
                                                        })
                                                        .then(Commands.argument("type", StringArgumentType.word())
                                                                .suggests((ctx, builder) -> suggestMakeupCardTypes(builder))
                                                                .executes(ctx -> {
                                                                    handleAdminMakeupCardRemove(
                                                                            ctx.getSource().getSender(),
                                                                            StringArgumentType.getString(ctx, "player"),
                                                                            IntegerArgumentType.getInteger(ctx, "amount"),
                                                                            StringArgumentType.getString(ctx, "type")
                                                                    );
                                                                    return Command.SINGLE_SUCCESS;
                                                                })))))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 100000))
                                                        .executes(ctx -> {
                                                            handleAdminMakeupCardSet(
                                                                    ctx.getSource().getSender(),
                                                                    StringArgumentType.getString(ctx, "player"),
                                                                    IntegerArgumentType.getInteger(ctx, "amount")
                                                            );
                                                            return Command.SINGLE_SUCCESS;
                                                        }))))
                                .then(Commands.literal("info")
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                                .executes(ctx -> {
                                                    handleAdminMakeupCardInfo(
                                                            ctx.getSource().getSender(),
                                                            StringArgumentType.getString(ctx, "player")
                                                    );
                                                    return Command.SINGLE_SUCCESS;
                                                }))))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            handleAdminReset(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "player"));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("resetcooldown")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            handleAdminResetCooldown(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "player"));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("givebox")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .then(Commands.argument("pack", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestPackIds(builder))
                                                .executes(ctx -> {
                                                    giveBox(ctx.getSource().getSender(),
                                                            StringArgumentType.getString(ctx, "player"),
                                                            StringArgumentType.getString(ctx, "pack"),
                                                            1);
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                                                        .executes(ctx -> {
                                                            giveBox(ctx.getSource().getSender(),
                                                                    StringArgumentType.getString(ctx, "player"),
                                                                    StringArgumentType.getString(ctx, "pack"),
                                                                    IntegerArgumentType.getInteger(ctx, "amount"));
                                                            return Command.SINGLE_SUCCESS;
                                                        }))))));
    }

    private void handleCalendarCommand(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            messageManager.send(sender, "admin.console-player-only");
            return;
        }
        Consumer<Player> opener = this.calendarOpener;
        if (opener != null) {
            opener.accept(player);
            return;
        }
        messageManager.send(player, "calendar.unavailable");
        sendStatus(player);
    }

    private void sendStatus(Player player) {
        databaseManager.loadPlayer(player.getUniqueId(), player.getName()).whenComplete((data, ex) -> {
            if (!plugin.isEnabled()) return;
            if (ex != null || data == null) {
                plugin.getLogger().warning("Failed to load check-in status for " + player.getName() + ": "
                        + (ex != null ? ex.getMessage() : "null"));
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (player.isOnline()) {
                        messageManager.send(player, "shop.db-error");
                    }
                });
                return;
            }
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (!player.isOnline()) return;
                long now = System.currentTimeMillis();
                boolean avail = checkInManager.canCheckIn(data, now);
                String statusText = avail
                        ? messageManager.getRaw("checkin.status-available")
                        : messageManager.getRaw("checkin.status-cooldown")
                                .replace("%remaining%", checkInManager.getRemainingFormatted(data, now));
                messageManager.send(player, "checkin.status", Map.of(
                        "%streak%", String.valueOf(data.streak()),
                        "%total%", String.valueOf(data.totalDays()),
                        "%available%", statusText
                ));
            });
        });
    }

    private void handleAdminMakeup(CommandSender sender, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            checkInManager.makeupCheckIn(target, sender.getName(), () -> {}, (streak, total) ->
                    messageManager.send(sender, "admin.makeup-success", Map.of(
                            "%player%", target.getName(),
                            "%streak%", String.valueOf(streak),
                            "%total%", String.valueOf(total)
                    )));
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            if (ex != null) {
                plugin.getLogger().warning("Failed to lookup offline player for makeup (" + targetName + "): " + ex.getMessage());
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> messageManager.send(sender, "shop.db-error"));
                return;
            }
            if (opt.isEmpty()) {
                Bukkit.getGlobalRegionScheduler().run(plugin, t ->
                        messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName)));
                return;
            }
            PlayerCheckInData data = opt.get();
            long now = System.currentTimeMillis();
            PlayerCheckInData updated = computeOfflineMakeupData(data, now);
            databaseManager.savePlayer(updated).whenComplete((ignored, saveEx) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (saveEx != null) {
                        plugin.getLogger().severe("Failed to save offline makeup for " + data.playerName() + ": " + saveEx.getMessage());
                        messageManager.send(sender, "shop.db-error");
                        return;
                    }
                    messageManager.send(sender, "admin.makeup-success", Map.of(
                            "%player%", data.playerName(),
                            "%streak%", String.valueOf(updated.streak()),
                            "%total%", String.valueOf(updated.totalDays())
                    ));
                });
            });
        });
    }

    private void handleAdminReset(CommandSender sender, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            checkInManager.resetPlayer(target.getUniqueId(), target.getName(), sender.getName(), () ->
                    messageManager.send(sender, "admin.reset-success", Map.of("%player%", target.getName())));
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            if (ex != null) {
                plugin.getLogger().warning("Failed to lookup offline player for reset (" + targetName + "): " + ex.getMessage());
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> messageManager.send(sender, "shop.db-error"));
                return;
            }
            if (opt.isEmpty()) {
                Bukkit.getGlobalRegionScheduler().run(plugin, t ->
                        messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName)));
                return;
            }
            PlayerCheckInData data = opt.get();
            checkInManager.resetPlayer(data.uuid(), data.playerName(), sender.getName(), () ->
                    messageManager.send(sender, "admin.reset-success", Map.of("%player%", data.playerName())));
        });
    }

    private void handleAdminResetCooldown(CommandSender sender, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            checkInManager.resetCooldown(target, sender.getName(), () ->
                    messageManager.send(sender, "admin.reset-cooldown-success", Map.of("%player%", target.getName())));
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            if (ex != null) {
                plugin.getLogger().warning("Failed to lookup offline player for resetcooldown (" + targetName + "): " + ex.getMessage());
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> messageManager.send(sender, "shop.db-error"));
                return;
            }
            if (opt.isEmpty()) {
                Bukkit.getGlobalRegionScheduler().run(plugin, t ->
                        messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName)));
                return;
            }
            PlayerCheckInData data = opt.get();
            long now = System.currentTimeMillis();
            long adjustedEpoch = computeOfflineResetCooldownEpoch(data, now);
            PlayerCheckInData updated = new PlayerCheckInData(
                    data.uuid(), data.playerName(), data.streak(), data.totalDays(), adjustedEpoch
            );
            databaseManager.savePlayer(updated).whenComplete((ignored, saveEx) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (saveEx != null) {
                        plugin.getLogger().severe("Failed to save offline resetcooldown for " + data.playerName() + ": " + saveEx.getMessage());
                        messageManager.send(sender, "shop.db-error");
                        return;
                    }
                    messageManager.send(sender, "admin.reset-cooldown-success", Map.of("%player%", data.playerName()));
                });
            });
        });
    }

    private PlayerCheckInData computeOfflineMakeupData(PlayerCheckInData data, long nowMillis) {
        int nextTotal = data.totalDays() + 1;
        if (!checkInManager.canCheckIn(data, nowMillis)) {
            int nextStreak = Math.max(1, data.streak() + 1);
            long preservedEpoch = data.lastCheckInEpoch() > 0 ? data.lastCheckInEpoch() : nowMillis;
            return new PlayerCheckInData(data.uuid(), data.playerName(), nextStreak, nextTotal, preservedEpoch);
        }
        int nextStreak;
        long nextEpoch;
        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            long graceMillis = configManager.getGraceHours() > 0
                    ? configManager.getGraceHours() * 3600_000L
                    : MIN_ZERO_GRACE_BUFFER_MILLIS;
            long maxWindow = cooldownMillis + graceMillis;
            boolean bridgeable = data.lastCheckInEpoch() > 0 && (nowMillis - data.lastCheckInEpoch()) <= (maxWindow + cooldownMillis);
            nextStreak = bridgeable ? Math.max(1, data.streak() + 1) : 1;
            nextEpoch = Math.max(1L, nowMillis - cooldownMillis - 1000L);
        } else {
            long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
            long prevCycleStart = currentCycleStart - 86_400_000L;
            long twoDaysAgoStart = prevCycleStart - 86_400_000L;
            boolean bridgeable = data.lastCheckInEpoch() > 0 && data.lastCheckInEpoch() >= twoDaysAgoStart;
            nextStreak = bridgeable ? Math.max(1, data.streak() + 1) : 1;
            nextEpoch = Math.max(data.lastCheckInEpoch(), prevCycleStart + 1000L);
        }
        return new PlayerCheckInData(data.uuid(), data.playerName(), nextStreak, nextTotal, nextEpoch);
    }

    private long computeOfflineResetCooldownEpoch(PlayerCheckInData data, long nowMillis) {
        if (data.lastCheckInEpoch() <= 0 && data.streak() <= 0) {
            return 0L;
        }
        if (checkInManager.canCheckIn(data, nowMillis)) {
            return data.lastCheckInEpoch();
        }
        if ("COOLDOWN_24H".equals(configManager.getCheckInMode())) {
            long cooldownMillis = configManager.getCooldownHours() * 3600_000L;
            return Math.max(1L, nowMillis - cooldownMillis - 1000L);
        }
        long currentCycleStart = getCurrentUtcCycleStartMillis(nowMillis);
        return Math.max(1L, currentCycleStart - 1000L);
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

    private void giveBox(CommandSender sender, String targetName, String packId, int amount) {
        if (!configManager.isGiftBoxEnabled()) {
            messageManager.send(sender, "giftbox.disabled");
            return;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
            return;
        }
        RandomPack pack = packManager.getPack(packId);
        if (pack == null) {
            messageManager.send(sender, "pack.not-found", Map.of("%pack%", packId));
            return;
        }
        for (int i = 0; i < amount; i++) {
            ItemStack box = packManager.createGiftBox(packId);
            if (box != null) {
                packManager.giveItemSafe(target, box);
            }
        }
        messageManager.send(
                sender,
                "giftbox.given",
                Map.of(
                        "%amount%", String.valueOf(amount),
                        "%player%", target.getName()
                ),
                Map.of("%pack%", MINI.deserialize(pack.displayName()))
        );
    }

    private CompletableFuture<Suggestions> suggestPackIds(SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        for (String packId : packManager.getPackIds()) {
            if (packId.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(packId);
            }
        }
        return builder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestReleaseChannels(SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        if ("latest".startsWith(remaining)) {
            builder.suggest("latest", MessageComponentSerializer.message().serialize(messageManager.get("updater.suggest-latest")));
        }
        if ("prerelease".startsWith(remaining)) {
            builder.suggest("prerelease", MessageComponentSerializer.message().serialize(messageManager.get("updater.suggest-prerelease")));
        }
        return builder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestUpdateTargets(SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        if ("check".startsWith(remaining)) {
            builder.suggest("check", MessageComponentSerializer.message().serialize(messageManager.get("updater.suggest-check")));
        }
        if ("latest".startsWith(remaining)) {
            builder.suggest("latest", MessageComponentSerializer.message().serialize(messageManager.get("updater.suggest-latest")));
        }
        if ("prerelease".startsWith(remaining)) {
            builder.suggest("prerelease", MessageComponentSerializer.message().serialize(messageManager.get("updater.suggest-prerelease")));
        }
        return builder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestOnlinePlayers(SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(player.getName());
            }
        }
        return builder.buildFuture();
    }

    private void runUpdateCheck(CommandSender sender, String channel) {
        if (!configManager.getConfig().getBoolean("updater.enabled", true)) {
            messageManager.send(sender, "updater.disabled");
            return;
        }
        messageManager.send(sender, "updater.checking");
        String normalized = channel == null ? "" : channel.trim().toLowerCase(Locale.ROOT);
        boolean isPrerelease = "prerelease".equals(normalized) || "beta".equals(normalized) || "dev".equals(normalized);
        updater.fetchRelease(channel, true).whenComplete((info, ex) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (ex != null || info == null) {
                    Throwable cause = ex != null && ex.getCause() != null ? ex.getCause() : ex;
                    String errMsg = cause != null && cause.getMessage() != null ? cause.getMessage() : "unknown";
                    messageManager.send(sender, "updater.check-failed", Map.of("%error%", errMsg));
                    return;
                }
                String key = isPrerelease ? "updater.latest-prerelease" : "updater.latest-stable";
                messageManager.send(sender, key, Map.of(
                        "%latest%", info.tag(),
                        "%current%", updater.getCurrentVersion()
                ));
                if (updater.isNewer(info.tag())) {
                    messageManager.sendNoPrefix(sender, "updater.available-notify", Map.of(
                            "%latest%", info.tag(),
                            "%current%", updater.getCurrentVersion()
                    ));
                } else {
                    messageManager.send(sender, "updater.up-to-date", Map.of(
                            "%version%", updater.getCurrentVersion()
                    ));
                }
            });
        });
    }

    private void runUpdate(CommandSender sender, String tag) {
        if (!configManager.getConfig().getBoolean("updater.enabled", true)) {
            messageManager.send(sender, "updater.disabled");
            return;
        }
        String displayTag = (tag == null || tag.isBlank()) ? "latest" : tag;
        messageManager.send(sender, "updater.downloading", Map.of("%tag%", displayTag));
        updater.downloadAndInstall(tag).thenAccept(res -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (!res.success()) {
                    String errText = res.errorKey() != null
                            ? messageManager.getPlain(res.errorKey(), res.errorPlaceholders())
                            : (res.error() != null ? res.error() : "unknown");
                    messageManager.send(sender, "updater.failed", Map.of("%error%", errText));
                } else if (res.directReplaced()) {
                    messageManager.send(sender, "updater.updated-direct", Map.of("%tag%", res.tag()));
                } else {
                    messageManager.send(sender, "updater.updated-folder", Map.of("%tag%", res.tag()));
                }
            });
        });
    }

    private void handleAnimationCommand(CommandSender sender, String rawArg) {
        if (!(sender instanceof Player player)) {
            messageManager.send(sender, "admin.console-player-only");
            return;
        }
        if (rawArg == null || rawArg.isBlank()) {
            databaseManager.getPlayerDrawAnimationMode(player.getUniqueId()).whenComplete((personalOpt, err) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    DrawAnimationMode effective = (err == null && personalOpt != null && personalOpt.isPresent())
                            ? personalOpt.get()
                            : drawAnimationMenu.getGlobalDefaultMode();
                    String sourceText = messageManager.getPlain(
                            (err == null && personalOpt != null && personalOpt.isPresent())
                                    ? "pack.draw-anim-source-personal"
                                    : "pack.draw-anim-source-global",
                            Map.of()
                    );
                    messageManager.send(player, "pack.draw-anim-status", Map.of(
                            "%mode%", formatAnimModeName(effective),
                            "%note%", formatAnimModeNote(effective),
                            "%source%", sourceText
                    ));
                });
            });
            return;
        }

        String normalized = rawArg.trim().toLowerCase(Locale.ROOT);
        if ("default".equals(normalized) || "reset".equals(normalized)) {
            drawAnimationMenu.setPlayerModeAsync(player.getUniqueId(), null).whenComplete((v, err) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    DrawAnimationMode globalDefault = drawAnimationMenu.getGlobalDefaultMode();
                    messageManager.send(player, "pack.draw-anim-reset", Map.of(
                            "%mode%", formatAnimModeName(globalDefault),
                            "%note%", formatAnimModeNote(globalDefault)
                    ));
                });
            });
            return;
        }

        DrawAnimationMode target = DrawAnimationMode.fromNullable(normalized);
        if (target == null) {
            messageManager.send(player, "pack.draw-anim-usage");
            return;
        }

        drawAnimationMenu.setPlayerModeAsync(player.getUniqueId(), target).whenComplete((v, err) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                messageManager.send(player, "pack.draw-anim-set", Map.of(
                        "%mode%", formatAnimModeName(target),
                        "%note%", formatAnimModeNote(target)
                ));
            });
        });
    }

    private String formatAnimModeName(DrawAnimationMode mode) {
        return messageManager.getPlain(
                mode == DrawAnimationMode.TRUE_RANDOM ? "pack.draw-mode-true-name" : "pack.draw-mode-pseudo-name",
                Map.of()
        );
    }

    private String formatAnimModeNote(DrawAnimationMode mode) {
        return messageManager.getPlain(
                mode == DrawAnimationMode.TRUE_RANDOM ? "pack.draw-mode-true-note" : "pack.draw-mode-pseudo-note",
                Map.of()
        );
    }

    private CompletableFuture<Suggestions> suggestMakeupCardTypes(SuggestionsBuilder builder) {
        String prefix = builder.getRemainingLowerCase();
        for (String opt : new String[]{"auto", "system", "item"}) {
            if (opt.startsWith(prefix)) {
                builder.suggest(opt);
            }
        }
        return builder.buildFuture();
    }

    private void handlePlayerMakeupDate(CommandSender sender, String rawDate) {
        if (!(sender instanceof Player player)) {
            messageManager.send(sender, "admin.console-player-only");
            return;
        }
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(rawDate.trim());
        } catch (Exception e) {
            messageManager.send(player, "makeup.invalid-date");
            return;
        }
        checkInManager.attemptPlayerMakeup(player, parsed, null);
    }

    private void handlePlayerMakeupDeposit(CommandSender sender, String rawAmount) {
        if (!(sender instanceof Player player)) {
            messageManager.send(sender, "admin.console-player-only");
            return;
        }
        if (!configManager.isMakeupEnabled()) {
            messageManager.send(player, "makeup.disabled");
            return;
        }
        if ("ITEM".equals(configManager.getMakeupStorageMode())) {
            messageManager.send(player, "makeup.deposit-disabled-item-mode");
            return;
        }
        if (makeupCardService == null) return;
        int maxAmount;
        if ("all".equalsIgnoreCase(rawAmount.trim())) {
            maxAmount = Integer.MAX_VALUE;
        } else {
            try {
                maxAmount = Integer.parseInt(rawAmount.trim());
                if (maxAmount <= 0) {
                    messageManager.send(player, "makeup.deposit-invalid-amount");
                    return;
                }
            } catch (NumberFormatException e) {
                messageManager.send(player, "makeup.deposit-invalid-amount");
                return;
            }
        }
        int invCount = makeupCardService.countInventoryCards(player);
        if (invCount <= 0) {
            messageManager.send(player, "makeup.deposit-none");
            return;
        }
        makeupCardService.depositInventoryCards(player, maxAmount).whenComplete((deposited, ex) -> {
            if (!plugin.isEnabled()) return;
            player.getScheduler().run(plugin, t -> {
                if (!player.isOnline()) return;
                if (ex != null || deposited == null || deposited <= 0) {
                    messageManager.send(player, "shop.db-error");
                    return;
                }
                databaseManager.loadPlayer(player.getUniqueId(), player.getName()).thenAccept(data -> {
                    int bal = data != null ? data.makeupCards() : deposited;
                    player.getScheduler().run(plugin, t2 -> {
                        if (player.isOnline()) {
                            messageManager.send(player, "makeup.deposit-success", Map.of(
                                    "%amount%", String.valueOf(deposited),
                                    "%balance%", String.valueOf(bal)
                            ));
                        }
                    }, null);
                });
            }, null);
        });
    }

    private MakeupCardService.DeliveryMode parseDeliveryMode(String rawType) {
        if (rawType == null) return MakeupCardService.DeliveryMode.AUTO;
        return switch (rawType.trim().toLowerCase(Locale.ROOT)) {
            case "system" -> MakeupCardService.DeliveryMode.SYSTEM;
            case "item" -> MakeupCardService.DeliveryMode.ITEM;
            default -> MakeupCardService.DeliveryMode.AUTO;
        };
    }

    private void handleAdminMakeupCardGive(CommandSender sender, String targetName, int amount, String rawType) {
        if (makeupCardService == null) return;
        MakeupCardService.DeliveryMode mode = parseDeliveryMode(rawType);
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            makeupCardService.giveMakeupCards(target, amount, mode).whenComplete((toSystem, ex) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (ex != null) {
                        messageManager.send(sender, "shop.db-error");
                        return;
                    }
                    String typeLabel = messageManager.getPlain(
                            Boolean.TRUE.equals(toSystem) ? "makeup.type-system" : "makeup.type-item", Map.of()
                    );
                    messageManager.send(sender, "admin.makeupcard-give", Map.of(
                            "%player%", target.getName(),
                            "%amount%", String.valueOf(amount),
                            "%type%", typeLabel
                    ));
                    if (target.isOnline()) {
                        messageManager.send(target, "makeup.received", Map.of(
                                "%amount%", String.valueOf(amount),
                                "%type%", typeLabel
                        ));
                    }
                });
            });
            return;
        }
        if (mode == MakeupCardService.DeliveryMode.ITEM) {
            messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (ex != null || opt == null || opt.isEmpty()) {
                    messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                    return;
                }
                PlayerCheckInData data = opt.get();
                makeupCardService.adjustSystemCards(data.uuid(), data.playerName(), amount).whenComplete((newBal, adjEx) -> {
                    if (!plugin.isEnabled()) return;
                    Bukkit.getGlobalRegionScheduler().run(plugin, t2 -> {
                        if (adjEx != null) {
                            messageManager.send(sender, "shop.db-error");
                            return;
                        }
                        messageManager.send(sender, "admin.makeupcard-give", Map.of(
                                "%player%", data.playerName(),
                                "%amount%", String.valueOf(amount),
                                "%type%", messageManager.getPlain("makeup.type-system", Map.of())
                        ));
                    });
                });
            });
        });
    }

    private void handleAdminMakeupCardRemove(CommandSender sender, String targetName, int amount, String rawType) {
        if (makeupCardService == null) return;
        MakeupCardService.DeliveryMode mode = parseDeliveryMode(rawType);
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null && mode == MakeupCardService.DeliveryMode.ITEM) {
            int removed = makeupCardService.removeInventoryCards(target, amount);
            messageManager.send(sender, "admin.makeupcard-remove", Map.of(
                    "%player%", target.getName(),
                    "%amount%", String.valueOf(removed),
                    "%type%", messageManager.getPlain("makeup.type-item", Map.of())
            ));
            return;
        }
        if (target != null) {
            makeupCardService.adjustSystemCards(target.getUniqueId(), target.getName(), -amount).whenComplete((newBal, ex) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (ex != null) {
                        messageManager.send(sender, "shop.db-error");
                        return;
                    }
                    messageManager.send(sender, "admin.makeupcard-remove", Map.of(
                            "%player%", target.getName(),
                            "%amount%", String.valueOf(amount),
                            "%type%", messageManager.getPlain("makeup.type-system", Map.of())
                    ));
                });
            });
            return;
        }
        if (mode == MakeupCardService.DeliveryMode.ITEM) {
            messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (ex != null || opt == null || opt.isEmpty()) {
                    messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                    return;
                }
                PlayerCheckInData data = opt.get();
                makeupCardService.adjustSystemCards(data.uuid(), data.playerName(), -amount).whenComplete((newBal, adjEx) -> {
                    if (!plugin.isEnabled()) return;
                    Bukkit.getGlobalRegionScheduler().run(plugin, t2 -> {
                        if (adjEx != null) {
                            messageManager.send(sender, "shop.db-error");
                            return;
                        }
                        messageManager.send(sender, "admin.makeupcard-remove", Map.of(
                                "%player%", data.playerName(),
                                "%amount%", String.valueOf(amount),
                                "%type%", messageManager.getPlain("makeup.type-system", Map.of())
                        ));
                    });
                });
            });
        });
    }

    private void handleAdminMakeupCardSet(CommandSender sender, String targetName, int amount) {
        if (makeupCardService == null) return;
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            makeupCardService.setSystemCards(target.getUniqueId(), target.getName(), amount).whenComplete((newBal, ex) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (ex != null) {
                        messageManager.send(sender, "shop.db-error");
                        return;
                    }
                    messageManager.send(sender, "admin.makeupcard-set", Map.of(
                            "%player%", target.getName(),
                            "%amount%", String.valueOf(newBal)
                    ));
                });
            });
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (ex != null || opt == null || opt.isEmpty()) {
                    messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                    return;
                }
                PlayerCheckInData data = opt.get();
                makeupCardService.setSystemCards(data.uuid(), data.playerName(), amount).whenComplete((newBal, setEx) -> {
                    if (!plugin.isEnabled()) return;
                    Bukkit.getGlobalRegionScheduler().run(plugin, t2 -> {
                        if (setEx != null) {
                            messageManager.send(sender, "shop.db-error");
                            return;
                        }
                        messageManager.send(sender, "admin.makeupcard-set", Map.of(
                                "%player%", data.playerName(),
                                "%amount%", String.valueOf(newBal)
                        ));
                    });
                });
            });
        });
    }

    private void handleAdminMakeupCardInfo(CommandSender sender, String targetName) {
        if (makeupCardService == null) return;
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null) {
            databaseManager.loadPlayer(target.getUniqueId(), target.getName()).whenComplete((data, ex) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    int sys = data != null ? data.makeupCards() : 0;
                    int inv = target.isOnline() ? makeupCardService.countInventoryCards(target) : 0;
                    messageManager.send(sender, "admin.makeupcard-info", Map.of(
                            "%player%", target.getName(),
                            "%system%", String.valueOf(sys),
                            "%item%", String.valueOf(inv),
                            "%total%", String.valueOf(sys + inv)
                    ));
                });
            });
            return;
        }
        databaseManager.loadPlayerByName(targetName).whenComplete((opt, ex) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                if (ex != null || opt == null || opt.isEmpty()) {
                    messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                    return;
                }
                PlayerCheckInData data = opt.get();
                messageManager.send(sender, "admin.makeupcard-info", Map.of(
                        "%player%", data.playerName(),
                        "%system%", String.valueOf(data.makeupCards()),
                        "%item%", "0",
                        "%total%", String.valueOf(data.makeupCards())
                ));
            });
        });
    }
}
