package de.example.goldtrail;

import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

import java.util.Locale;

public final class ItemSizeResolver {

    private ItemSizeResolver() {}

    public static float resolve(ItemStack stack) {

        if (stack == null || stack.isEmpty()) {
            return 0.92F;
        }

        String path = Registries.ITEM
                .getId(stack.getItem())
                .getPath()
                .toLowerCase(Locale.ROOT);

        if (containsAny(path,
                "trident", "mace", "spear",
                "fishing_rod", "polearm",
                "lightning_rod")) {
            return 1.62F;
        }

        if (containsAny(path,
                "sword", "pickaxe", "axe",
                "shovel", "hoe", "bow",
                "crossbow", "shield", "staff",
                "wand", "shears")) {
            return 1.28F;
        }

        if (containsAny(path,
                "seed", "nugget", "ingot",
                "shard", "dust", "dye",
                "feather", "string", "paper",
                "stick", "arrow", "flint")) {
            return 0.72F;
        }

        int maxCount = stack.getMaxCount();

        if (maxCount == 1) return 1.16F;
        if (maxCount <= 16) return 0.96F;

        return 0.90F;
    }

    private static boolean containsAny(
            String value, String... fragments) {

        for (String fragment : fragments) {
            if (value.contains(fragment)) {
                return true;
            }
        }

        return false;
    }
}
