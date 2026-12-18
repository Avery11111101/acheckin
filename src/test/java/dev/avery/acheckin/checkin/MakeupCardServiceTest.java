package dev.avery.acheckin.checkin;

import dev.avery.acheckin.storage.PlayerCheckInData;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MakeupCardServiceTest {

    @Test
    void adjacentMakeupDaysAndProgressiveCostMatchesSpec() {
        String formula = "1 + {consecutive_makeup}";
        LocalDate d10 = LocalDate.of(2026, 12, 10);
        LocalDate d11 = LocalDate.of(2026, 12, 11);
        LocalDate d12 = LocalDate.of(2026, 12, 12);

        // 第 1 天單獨補簽：相鄰 0 天 -> 花 1 張
        int adj1 = MakeupCardService.countAdjacentMakeupDays(Set.of(), d10);
        assertEquals(0, adj1);
        int cost1 = MakeupCardService.computeMakeupCost(formula, adj1, 5, 10);
        assertEquals(1, cost1);

        // 第 2 天緊鄰補簽：相鄰 1 天 -> 花 2 張（累計 1 + 2 = 3）
        int adj2 = MakeupCardService.countAdjacentMakeupDays(Set.of(d10), d11);
        assertEquals(1, adj2);
        int cost2 = MakeupCardService.computeMakeupCost(formula, adj2, 6, 11);
        assertEquals(2, cost2);

        // 第 3 天緊鄰補簽：相鄰 2 天 -> 花 3 張（累計 1 + 2 + 3 = 6）
        int adj3 = MakeupCardService.countAdjacentMakeupDays(Set.of(d10, d11), d12);
        assertEquals(2, adj3);
        int cost3 = MakeupCardService.computeMakeupCost(formula, adj3, 7, 12);
        assertEquals(3, cost3);

        // 跳過一天補 14 號（不與 10~12 相鄰）：相鄰 0 天 -> 回到 1 張
        LocalDate d14 = LocalDate.of(2026, 12, 14);
        assertEquals(0, MakeupCardService.countAdjacentMakeupDays(Set.of(d10, d11, d12), d14));
        assertEquals(1, MakeupCardService.computeMakeupCost(formula, 0, 7, 12));

        // 固定公式 "1" 恆為 1 張
        assertEquals(1, MakeupCardService.computeMakeupCost("1", 5, 10, 20));
    }

    @Test
    void consumptionPlanRespectsStorageModeAndHybridPriority() {
        // BOTH：優先扣系統，不足再扣背包
        MakeupCardService.ConsumptionPlan hybrid = MakeupCardService.planConsumption("BOTH", 2, 5, 4);
        assertNotNull(hybrid);
        assertEquals(2, hybrid.fromSystem());
        assertEquals(2, hybrid.fromInventory());
        assertEquals(4, hybrid.total());

        // BOTH：系統足夠時不動背包
        MakeupCardService.ConsumptionPlan sysOnly = MakeupCardService.planConsumption("BOTH", 5, 3, 2);
        assertNotNull(sysOnly);
        assertEquals(2, sysOnly.fromSystem());
        assertEquals(0, sysOnly.fromInventory());

        // BOTH：總額不足回傳 null
        assertNull(MakeupCardService.planConsumption("BOTH", 1, 1, 3));

        // SYSTEM：只看系統額度
        assertNull(MakeupCardService.planConsumption("SYSTEM", 1, 10, 2));
        MakeupCardService.ConsumptionPlan sysMode = MakeupCardService.planConsumption("SYSTEM", 3, 0, 2);
        assertNotNull(sysMode);
        assertEquals(2, sysMode.fromSystem());
        assertEquals(0, sysMode.fromInventory());

        // ITEM：只看背包實體卡
        assertNull(MakeupCardService.planConsumption("ITEM", 10, 1, 2));
        MakeupCardService.ConsumptionPlan itemMode = MakeupCardService.planConsumption("ITEM", 0, 4, 3);
        assertNotNull(itemMode);
        assertEquals(0, itemMode.fromSystem());
        assertEquals(3, itemMode.fromInventory());
    }

    @Test
    void computeDateMakeupDataReconnectsBrokenStreakAcrossTodayAndPast() {
        UUID uuid = UUID.randomUUID();
        LocalDate today = LocalDate.of(2026, 12, 18);
        LocalDate d15 = LocalDate.of(2026, 12, 15);
        LocalDate d16 = LocalDate.of(2026, 12, 16);
        LocalDate d17 = LocalDate.of(2026, 12, 17);

        // 玩家在 15 號、16 號簽到，17 號漏簽，18 號今天已正常簽到（streak 歸 1）
        Map<LocalDate, Boolean> history = new HashMap<>();
        history.put(d15, false);
        history.put(d16, false);
        history.put(today, false);

        long todayEpoch = today.atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
        PlayerCheckInData before = new PlayerCheckInData(uuid, "Avery", 1, 3, todayEpoch, 5);

        assertTrue(CheckInManager.isDateAlreadyCheckedIn(before, history, d16));
        assertFalse(CheckInManager.isDateAlreadyCheckedIn(before, history, d17));

        // 補簽 17 號後：15, 16, 17, 18 連成 4 天！
        PlayerCheckInData after = CheckInManager.computeDateMakeupData(
                before, "Avery", d17, today, history, 4, todayEpoch + 60_000L
        );
        assertEquals(4, after.streak());
        assertEquals(4, after.totalDays());
        assertEquals(4, after.makeupCards());
        assertEquals(todayEpoch, after.lastCheckInEpoch());
    }
}
