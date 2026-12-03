package dev.avery.acheckin.pack;

import org.bukkit.Material;

import java.util.List;

public record PackEntry(
        String id,
        double weight,
        Material material,
        int amount,
        String displayName,
        List<String> lore,
        List<String> commands
) {}
