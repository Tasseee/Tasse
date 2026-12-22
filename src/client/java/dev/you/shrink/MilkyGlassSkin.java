package dev.you.shrink;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * Builds a private, client-side frosted-glass skin texture.
 * The actual player model and its vanilla animation are kept; only its skin
 * material is replaced, so no original skin pixels can leak through.
 */
public final class MilkyGlassSkin {
    public static final Identifier TEXTURE = Identifier.of("shrink", "milky_glass_skin");

    private static boolean initialized;

    private MilkyGlassSkin() {
    }

    public static void initialize(MinecraftClient client) {
        if (initialized) {
            return;
        }

        NativeImage image = new NativeImage(NativeImage.Format.RGBA, 64, 64, false);
        try {
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    // Cloudy variation: enough depth to read as frosted glass,
                    // but no shapes, face marks, clothing or skin detail.
                    double cloudA = Math.sin(x * 0.17 + y * 0.105) * 2.2;
                    double cloudB = Math.cos(y * 0.205 - x * 0.075) * 1.7;
                    double cloudC = Math.sin((x + y) * 0.083) * 1.3;
                    double grain = (((x * 37 + y * 71 + x * y * 13) & 15) - 7.5) * 0.42;
                    double shade = cloudA + cloudB + cloudC + grain;

                    // Very faint reflection bands add a glass sheen without
                    // creating recognizable patterns on the UV atlas.
                    double bandDistance = Math.abs(((x + y * 0.42 + 5.0) % 23.0) - 11.5);
                    double reflection = bandDistance < 1.15
                            ? (1.0 - bandDistance / 1.15) * 5.0
                            : 0.0;

                    int red = clamp((int) Math.round(218 + shade + reflection), 0, 255);
                    int green = clamp((int) Math.round(234 + shade + reflection), 0, 255);
                    int blue = clamp((int) Math.round(243 + shade + reflection), 0, 255);
                    // Fully opaque: no original skin colors can bleed through the glass.
                    int alpha = 255;

                    int argb = (alpha << 24) | (red << 16) | (green << 8) | blue;
                    image.setColorArgb(x, y, argb);
                }
            }

            NativeImageBackedTexture texture = new NativeImageBackedTexture(
                    () -> "Shrink frosted milky glass skin",
                    image
            );
            client.getTextureManager().registerTexture(TEXTURE, texture);
            initialized = true;
        } catch (RuntimeException exception) {
            image.close();
            System.err.println("[Shrink] Could not initialize milky glass skin: "
                    + exception.getMessage());
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
