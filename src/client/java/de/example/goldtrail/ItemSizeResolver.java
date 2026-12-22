package de.example.goldtrail;

import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

import java.util.Locale;

/**
 * Visual-size profile for the held item.
 *
 * This deliberately uses item identity and form, never attack damage,
 * enchantments, attributes, or target results.
 */
public final class ItemSizeResolver {

    private ItemSizeResolver() {}

    public static float resolve(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0.78F;
        }

        String path = Registries.ITEM
                .getId(stack.getItem())
                .getPath()
                .toLowerCase(Locale.ROOT);

        // Long silhouettes create a wider, more sweeping arc.
        if (containsAny(path,
                "trident", "mace", "spear",
                "fishing_rod", "lightning_rod")) {
            return 1.58F;
        }

        // Broad tool heads and long handles.
        if (containsAny(path, "pickaxe", "axe")) {
            return 1.34F;
        }

        // Clear, medium-sized held silhouettes.
        if (containsAny(path, "sword")) {
            return 1.20F;
        }

        if (containsAny(path,
                "shovel", "hoe", "bow", "crossbow",
                "shears", "brush", "spyglass")) {
            return 1.12F;
        }

        // Compact items should produce a tighter, more delicate sweep.
        if (containsAny(path,
                "seed", "nugget", "ingot", "shard", "dust",
                "dye", "feather", "string", "paper", "stick",
                "arrow", "flint", "snowball", "egg",
                "ender_pearl", "fire_charge", "glowstone_dust")) {
            return 0.76F;
        }

        // A held block or ordinary item gets a restrained medium arc.
        if (stack.getMaxCount() == 1) {
            return 1.04F;
        }
        if (stack.getMaxCount() <= 16) {
            return 0.96F;
        }
        return 0.90F;
    }

    private static boolean containsAny(String value, String... fragments) {
        for (String fragment : fragments) {
            if (value.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
