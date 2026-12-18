package dev.avery.acheckin.placeholder;

import dev.avery.acheckin.checkin.CheckInManager;
import dev.avery.acheckin.checkin.MakeupCardService;
import dev.avery.acheckin.pack.PackManager;
import dev.avery.acheckin.pack.RandomPack;
import dev.avery.acheckin.storage.PlayerCheckInData;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * PlaceholderAPI 佔位符擴充，提供玩家簽到進度與禮包動態限購查詢。
 */
public class ACheckInPlaceholderExpansion extends PlaceholderExpansion {
    private final JavaPlugin plugin;
    private final CheckInManager checkInManager;
    private final PackManager packManager;
    private final MakeupCardService makeupCardService;

    public ACheckInPlaceholderExpansion(JavaPlugin plugin, CheckInManager checkInManager, PackManager packManager) {
        this(plugin, checkInManager, packManager, null);
    }

    public ACheckInPlaceholderExpansion(JavaPlugin plugin, CheckInManager checkInManager,
                                        PackManager packManager, MakeupCardService makeupCardService) {
        this.plugin = plugin;
        this.checkInManager = checkInManager;
        this.packManager = packManager;
        this.makeupCardService = makeupCardService;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "acheckin";
    }

    @Override
    public @NotNull String getAuthor() {
        return String.join(", ", plugin.getPluginMeta().getAuthors());
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) {
            return "";
        }
        String key = params.toLowerCase(Locale.ROOT);
        PlayerCheckInData data = checkInManager.getCachedPlayerData(player.getUniqueId(), player.getName());
        long now = System.currentTimeMillis();

        return switch (key) {
            case "streak" -> String.valueOf(data.streak());
            case "total_days" -> String.valueOf(data.totalDays());
            case "makeup_cards" -> String.valueOf(data.makeupCards());
            case "makeup_cards_total" -> {
                int invCards = (makeupCardService != null && player.isOnline() && player instanceof Player online)
                        ? makeupCardService.countInventoryCards(online)
                        : 0;
                yield String.valueOf(data.makeupCards() + invCards);
            }
            case "can_checkin" -> String.valueOf(checkInManager.canCheckIn(data, now));
            case "checked_in_today" -> String.valueOf(!checkInManager.canCheckIn(data, now));
            case "remaining_time" -> checkInManager.getRemainingFormatted(data, now);
            default -> {
                if (params.startsWith("pack_daily_limit_") && params.length() > "pack_daily_limit_".length()) {
                    String packId = params.substring("pack_daily_limit_".length());
                    RandomPack pack = packManager.getPack(packId);
                    if (pack == null) {
                        yield "0";
                    }
                    int limit = pack.resolveEffectiveDailyLimit(data);
                    yield limit < 0 ? "unlimited" : String.valueOf(limit);
                }
                yield null;
            }
        };
    }
}
