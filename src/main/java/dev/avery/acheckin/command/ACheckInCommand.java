package dev.avery.acheckin.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.HolidayManager;
import dev.avery.acheckin.config.ConfigManager;
import dev.avery.acheckin.economy.EconomyService;
import dev.avery.acheckin.gui.admin.AdminPanelCoordinator;
import dev.avery.acheckin.gui.shop.PackShopMenu;
import dev.avery.acheckin.i18n.MessageManager;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.storage.DatabaseManager;
import dev.avery.acheckin.updater.GitHubUpdater;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.MessageComponentSerializer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class ACheckInCommand {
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

    public ACheckInCommand(JavaPlugin plugin, ConfigManager configManager, MessageManager messageManager,
                           DatabaseManager databaseManager, CheckInManager checkInManager,
                           PackManager packManager, GitHubUpdater updater,
                           HolidayManager holidayManager, EconomyService economyService,
                           AdminPanelCoordinator adminPanel, PackShopMenu packShopMenu) {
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
    }

    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("acheckin")
                .requires(src -> src.getSender().hasPermission("acheckin.use"))
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        checkInManager.attemptCheckIn(player);
                    } else {
                        messageManager.send(ctx.getSource().getSender(), "admin.usage");
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("status").executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        databaseManager.loadPlayer(player.getUniqueId(), player.getName()).thenAccept(data ->
                                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                                    boolean avail = checkInManager.canCheckIn(data, System.currentTimeMillis());
                                    messageManager.send(player, "checkin.status", Map.of(
                                            "%streak%", String.valueOf(data.streak()),
                                            "%total%", String.valueOf(data.totalDays()),
                                            "%available%", String.valueOf(avail)
                                    ));
                                })
                        );
                    }
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("shop").executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        packShopMenu.open(player, 0);
                    }
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("preview")
                        .then(Commands.argument("pack", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    packManager.getPackIds().forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> {
                                    if (ctx.getSource().getSender() instanceof Player player) {
                                        String packId = StringArgumentType.getString(ctx, "pack");
                                        packManager.openPreview(player, packId);
                                    }
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("update")
                        .requires(src -> src.getSender().hasPermission("acheckin.admin"))
                        .executes(ctx -> {
                            runUpdate(ctx.getSource().getSender(), null);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("tag", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestUpdateTargets(builder))
                                .executes(ctx -> {
                                    String tag = StringArgumentType.getString(ctx, "tag");
                                    runUpdate(ctx.getSource().getSender(), tag);
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("admin")
                        .requires(src -> src.getSender().hasPermission("acheckin.admin"))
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
                            }
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("gui").executes(ctx -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                adminPanel.openMain(player);
                            }
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("makeup")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            CommandSender sender = ctx.getSource().getSender();
                                            String targetName = StringArgumentType.getString(ctx, "player");
                                            Player target = Bukkit.getPlayerExact(targetName);
                                            if (target == null) {
                                                messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                                                return Command.SINGLE_SUCCESS;
                                            }
                                            checkInManager.makeupCheckIn(target, sender.getName(), () -> {}, (streak, total) ->
                                                    messageManager.send(sender, "admin.makeup-success", Map.of(
                                                            "%player%", target.getName(),
                                                            "%streak%", String.valueOf(streak),
                                                            "%total%", String.valueOf(total)
                                                    )));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            CommandSender sender = ctx.getSource().getSender();
                                            String targetName = StringArgumentType.getString(ctx, "player");
                                            Player target = Bukkit.getPlayerExact(targetName);
                                            if (target == null) {
                                                messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                                                return Command.SINGLE_SUCCESS;
                                            }
                                            checkInManager.resetPlayer(target.getUniqueId(), target.getName(), sender.getName(), () ->
                                                    messageManager.send(sender, "admin.reset-success", Map.of("%player%", target.getName())));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("resetcooldown")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            CommandSender sender = ctx.getSource().getSender();
                                            String targetName = StringArgumentType.getString(ctx, "player");
                                            Player target = Bukkit.getPlayerExact(targetName);
                                            if (target == null) {
                                                messageManager.send(sender, "admin.player-not-found", Map.of("%player%", targetName));
                                                return Command.SINGLE_SUCCESS;
                                            }
                                            checkInManager.resetCooldown(target, sender.getName(), () ->
                                                    messageManager.send(sender, "admin.reset-cooldown-success", Map.of("%player%", target.getName())));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("givebox")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .then(Commands.argument("pack", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    packManager.getPackIds().forEach(builder::suggest);
                                                    return builder.buildFuture();
                                                })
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
        if (packManager.getPack(packId) == null) {
            messageManager.send(sender, "pack.not-found", Map.of("%pack%", packId));
            return;
        }
        for (int i = 0; i < amount; i++) {
            ItemStack box = packManager.createGiftBox(packId);
            if (box != null) {
                packManager.giveItemSafe(target, box);
            }
        }
        messageManager.send(sender, "giftbox.given", Map.of(
                "%amount%", String.valueOf(amount),
                "%pack%", packId,
                "%player%", target.getName()
        ));
    }

    private CompletableFuture<Suggestions> suggestUpdateTargets(SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        if ("latest".startsWith(remaining)) {
            builder.suggest("latest", MessageComponentSerializer.message().serialize(Component.text("正式版最新 (Latest Stable)")));
        }
        if ("prerelease".startsWith(remaining)) {
            builder.suggest("prerelease", MessageComponentSerializer.message().serialize(Component.text("測試版最新 (Latest Pre-release)")));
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

    private void runUpdate(CommandSender sender, String tag) {
        String displayTag = (tag == null || tag.isBlank()) ? "latest" : tag;
        messageManager.send(sender, "updater.downloading", Map.of("%tag%", displayTag));
        updater.downloadAndInstall(tag).thenAccept(res ->
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> {
                    if (!res.success()) {
                        messageManager.send(sender, "updater.failed", Map.of("%error%", res.error() != null ? res.error() : "unknown"));
                    } else if (res.directReplaced()) {
                        messageManager.send(sender, "updater.updated-direct", Map.of("%tag%", res.tag()));
                    } else {
                        messageManager.send(sender, "updater.updated-folder", Map.of("%tag%", res.tag()));
                    }
                })
        );
    }
}
