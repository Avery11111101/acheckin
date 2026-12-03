package dev.avery.acheckin.pack;

import java.util.List;

public record RandomPack(
        String id,
        String displayName,
        long expireHours,
        String appearanceMaterial,
        String skullTexture,
        int customModelData,
        String itemModel,
        List<PackEntry> entries,
        double totalWeight
) {}
