package dev.avery.acheckin.checkin;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 節日特殊簽到活動資料模型。
 */
public record HolidayEvent(
        String id,
        boolean enabled,
        String displayName,
        String startDate,
        String endDate,
        boolean oncePerEvent,
        List<String> itemsBase64,
        List<String> packs,
        List<String> giftBoxes,
        List<String> commands
) {
    private static final DateTimeFormatter MD_FORMAT = DateTimeFormatter.ofPattern("MM-dd");

    /**
     * 判斷指定日期是否落在此節日的活動區間內（支援跨年區間，例如 12-25 ~ 01-02）。
     */
    public boolean isActiveOn(LocalDate date) {
        if (!enabled) return false;
        MonthDay start = parseMonthDay(startDate);
        MonthDay end = parseMonthDay(endDate);
        if (start == null || end == null) return false;

        MonthDay current = MonthDay.from(date);
        if (!start.isAfter(end)) {
            return !current.isBefore(start) && !current.isAfter(end);
        } else {
            return !current.isBefore(start) || !current.isAfter(end);
        }
    }

    /**
     * 取得資料庫去重用的週期鍵值。
     * oncePerEvent=true 時為活動年份（跨年活動以起始年為準），false 時為當日 yyyy-MM-dd。
     */
    public String resolveCycleKey(LocalDate date) {
        if (!oncePerEvent) {
            return date.toString();
        }
        MonthDay start = parseMonthDay(startDate);
        MonthDay end = parseMonthDay(endDate);
        if (start != null && end != null && start.isAfter(end)) {
            MonthDay current = MonthDay.from(date);
            if (!current.isAfter(end)) {
                return String.valueOf(date.getYear() - 1);
            }
        }
        return String.valueOf(date.getYear());
    }

    public static MonthDay parseMonthDay(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return MonthDay.parse(raw.trim(), MD_FORMAT);
        } catch (Exception e) {
            return null;
        }
    }
}
