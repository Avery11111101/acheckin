package dev.avery.acheckin.pack;

import dev.avery.acheckin.economy.CurrencyType;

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
        int totalLimit,
        List<PackEntry> entries,
        double totalWeight
) {}
