package dev.avery.acheckin.pack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PackEntryDisplayComponentTest {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void nullItemDisplayComponentFallsBackToAir() {
        assertEquals("AIR", PLAIN.serialize(ItemSerializer.getDisplayComponent(null)));
    }

    @Test
    void customDisplayNameIsPreserved() {
        PackEntry entry = new PackEntry(
                "lucky_diamond", 1.0, Material.DIAMOND, 2, "<gold>幸運鑽石</gold>", List.of(), List.of(), ""
        );
        Component comp = entry.resolveDisplayComponent(MINI);
        assertEquals("幸運鑽石 x2", PLAIN.serialize(comp));
    }

    @Test
    void commandRewardUsesConfiguredDisplayName() {
        PackEntry entry = new PackEntry(
                "vip_cmd", 1.0, Material.STONE, 1, "<green>VIP 稱號</green>", List.of(), List.of("lp user %player% parent add vip"), ""
        );
        Component comp = entry.resolveDisplayComponent(MINI);
        assertEquals("VIP 稱號", PLAIN.serialize(comp));
    }

    @Test
    void replaceTextPreservesTranslatableComponent() {
        Component template = MINI.deserialize("<green>獲得 <yellow>%reward%</yellow>！</green>");
        Component translatable = Component.translatable("item.minecraft.diamond");
        Component replaced = template.replaceText(b -> b.matchLiteral("%reward%").replacement(translatable));

        assertTrue(containsTranslatableKey(replaced, "item.minecraft.diamond"));
    }

    private boolean containsTranslatableKey(Component component, String key) {
        if (component instanceof TranslatableComponent translatable && key.equals(translatable.key())) {
            return true;
        }
        for (Component child : component.children()) {
            if (containsTranslatableKey(child, key)) {
                return true;
            }
        }
        return false;
    }
}
