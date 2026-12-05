package dev.avery.acheckin.checkin;

import dev.avery.acheckin.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 節日特殊簽到管理員（讀取、儲存、新增、刪除 holidays.yml）。
 */
public class HolidayManager {
    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final Map<String, HolidayEvent> holidays = new LinkedHashMap<>();

    public HolidayManager(ConfigManager configManager) {
        this(null, configManager);
    }

    public HolidayManager(JavaPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        reload();
    }

    private Logger getLogger() {
        return plugin != null ? plugin.getLogger() : Bukkit.getLogger();
    }

    public void reload() {
        holidays.clear();
        ConfigurationSection sec = configManager.getHolidaysConfig().getConfigurationSection("holidays");
        if (sec == null) return;

        for (String id : sec.getKeys(false)) {
            ConfigurationSection h = sec.getConfigurationSection(id);
            if (h == null) continue;
            String startDate = h.getString("start-date", "12-24");
            String endDate = h.getString("end-date", "12-26");
            if (HolidayEvent.parseMonthDay(startDate) == null) {
                getLogger().warning("Holiday '" + id + "' has invalid start-date '" + startDate + "' (expected MM-dd).");
            }
            if (HolidayEvent.parseMonthDay(endDate) == null) {
                getLogger().warning("Holiday '" + id + "' has invalid end-date '" + endDate + "' (expected MM-dd).");
            }
            holidays.put(id, new HolidayEvent(
                    id,
                    h.getBoolean("enabled", false),
                    h.getString("display-name", id),
                    startDate,
                    endDate,
                    h.getBoolean("once-per-event", true),
                    h.getStringList("items"),
                    h.getStringList("packs"),
                    h.getStringList("gift-boxes"),
                    h.getStringList("commands")
            ));
        }
    }

    public HolidayEvent getHoliday(String id) {
        return holidays.get(id);
    }

    public Collection<HolidayEvent> getAllHolidays() {
        return Collections.unmodifiableCollection(holidays.values());
    }

    public List<HolidayEvent> getActiveHolidays(LocalDate date) {
        List<HolidayEvent> active = new ArrayList<>();
        for (HolidayEvent event : holidays.values()) {
            if (event.isActiveOn(date)) {
                active.add(event);
            }
        }
        return active;
    }

    public HolidayEvent createHoliday(String id) {
        HolidayEvent created = new HolidayEvent(
                id,
                true,
                "<red><bold>" + id + "</bold></red>",
                "12-24",
                "12-26",
                true,
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
        saveHoliday(created);
        return created;
    }

    public void saveHoliday(HolidayEvent event) {
        var cfg = configManager.getHolidaysConfig();
        String base = "holidays." + event.id();
        cfg.set(base + ".enabled", event.enabled());
        cfg.set(base + ".display-name", event.displayName());
        cfg.set(base + ".start-date", event.startDate());
        cfg.set(base + ".end-date", event.endDate());
        cfg.set(base + ".once-per-event", event.oncePerEvent());
        cfg.set(base + ".items", List.copyOf(event.itemsBase64()));
        cfg.set(base + ".packs", List.copyOf(event.packs()));
        cfg.set(base + ".gift-boxes", List.copyOf(event.giftBoxes()));
        cfg.set(base + ".commands", List.copyOf(event.commands()));
        configManager.saveHolidaysConfig();
        holidays.put(event.id(), event);
    }

    public void deleteHoliday(String id) {
        holidays.remove(id);
        configManager.getHolidaysConfig().set("holidays." + id, null);
        configManager.saveHolidaysConfig();
    }
}
