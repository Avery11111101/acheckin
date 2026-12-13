package dev.avery.acheckin.pack;

import dev.avery.acheckin.economy.CurrencyType;
import dev.avery.acheckin.storage.PlayerCheckInData;

import java.util.List;

/**
 * 加權隨機禮包設定資料模型。
 */
public record RandomPack(
        String id,
        String displayName,
        PackMode mode,
        long expireHours,
        String appearanceMaterial,
        String skullTexture,
        int customModelData,
        String itemModel,
        String appearanceItemBase64,
        double price,
        CurrencyType currency,
        int dailyLimit,
        String dailyLimitFormula,
        int totalLimit,
        List<PackCostItem> costItems,
        List<PackEntry> entries,
        double totalWeight
) {
    public RandomPack {
        dailyLimitFormula = dailyLimitFormula != null ? dailyLimitFormula.trim() : "";
        costItems = costItems != null ? List.copyOf(costItems) : List.of();
        entries = entries != null ? List.copyOf(entries) : List.of();
    }

    /**
     * 向下相容建構子（供未設定公式與提交物品的既有呼叫端與測試使用）。
     */
    public RandomPack(
            String id,
            String displayName,
            PackMode mode,
            long expireHours,
            String appearanceMaterial,
            String skullTexture,
            int customModelData,
            String itemModel,
            String appearanceItemBase64,
            double price,
            CurrencyType currency,
            int dailyLimit,
            int totalLimit,
            List<PackEntry> entries,
            double totalWeight
    ) {
        this(
                id, displayName, mode, expireHours,
                appearanceMaterial, skullTexture, customModelData, itemModel, appearanceItemBase64,
                price, currency, dailyLimit, dailyLimit > 0 ? String.valueOf(dailyLimit) : "",
                totalLimit, List.of(), entries, totalWeight
        );
    }

    /**
     * 判斷此禮包是否符合商店上架條件（售價 > 0 或已設定提交物品）。
     */
    public boolean hasShopListing() {
        return price > 0.0 || !costItems.isEmpty();
    }

    /**
     * 判斷是否設定了每日限購（包含固定數字或數學公式）。
     */
    public boolean hasDailyLimit() {
        return LimitFormulaEvaluator.hasLimit(effectiveDailyLimitExpression());
    }

    /**
     * 取得有效的每日限購設定字串（優先取 dailyLimitFormula，否則回退至 dailyLimit）。
     */
    public String effectiveDailyLimitExpression() {
        if (!dailyLimitFormula.isBlank()) {
            return dailyLimitFormula;
        }
        return dailyLimit > 0 ? String.valueOf(dailyLimit) : "";
    }

    /**
     * 計算指定玩家的今日有效每日限購次數；-1 代表不限購，0 代表今日無購買資格。
     */
    public int resolveEffectiveDailyLimit(PlayerCheckInData data) {
        return LimitFormulaEvaluator.evaluateEffectiveLimit(effectiveDailyLimitExpression(), data);
    }

    public RandomPack withCostItems(List<PackCostItem> newCostItems) {
        return new RandomPack(
                id, displayName, mode, expireHours,
                appearanceMaterial, skullTexture, customModelData, itemModel, appearanceItemBase64,
                price, currency, dailyLimit, dailyLimitFormula, totalLimit, newCostItems, entries, totalWeight
        );
    }

    public RandomPack withDailyLimitFormula(String newFormula) {
        int parsedInt = 0;
        if (newFormula != null && !newFormula.isBlank()) {
            try {
                parsedInt = Math.max(0, Integer.parseInt(newFormula.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return new RandomPack(
                id, displayName, mode, expireHours,
                appearanceMaterial, skullTexture, customModelData, itemModel, appearanceItemBase64,
                price, currency, parsedInt, newFormula != null ? newFormula.trim() : "", totalLimit, costItems, entries, totalWeight
        );
    }
}
