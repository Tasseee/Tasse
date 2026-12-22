package dev.you.shrink;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Persistent, client-only settings for the Shrink visual effects. */
public final class ShrinkConfig {
    private static final Path FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("shrink-client.properties");

    public static boolean shrinkEnabled = true;
    public static boolean puddlesEnabled = true;
    public static boolean killAnimationEnabled = true;
    public static boolean wingsEnabled = true;
    public static boolean haloEnabled = true;
    public static boolean worldSparksEnabled = true;
    public static boolean groundMistEnabled = true;
    public static boolean goldenSwingTrailEnabled = true;
    public static boolean hideWingsInFirstPerson = true;
    public static boolean milkyGlassSelfEnabled = true;
    public static boolean droppedItemOutlineEnabled = true;

    public static float puddleIntensity = 1.05f;
    public static float killIntensity = 1.12f;
    public static float wingScale = 1.16f;
    public static float starDensity = 1.30f;
    public static float starIntensity = 1.25f;
    public static float starSize = 1.25f;
    public static float mistIntensity = 1.15f;
    public static float mistRange = 1.0f;
    public static float goldenTrailIntensity = 1.30f;

    private ShrinkConfig() {
    }

    public static void load() {
        if (!Files.exists(FILE)) {
            save();
            return;
        }

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(FILE)) {
            properties.load(reader);

            shrinkEnabled = getBoolean(properties, "shrinkEnabled", true);
            puddlesEnabled = getBoolean(properties, "puddlesEnabled", true);
            killAnimationEnabled = getBoolean(properties, "killAnimationEnabled", true);
            wingsEnabled = getBoolean(properties, "wingsEnabled", true);
            haloEnabled = getBoolean(properties, "haloEnabled", true);
            worldSparksEnabled = getBoolean(properties, "worldSparksEnabled", true);
            groundMistEnabled = getBoolean(properties, "groundMistEnabled", true);
            goldenSwingTrailEnabled = getBoolean(properties, "goldenSwingTrailEnabled", true);
            hideWingsInFirstPerson = getBoolean(properties, "hideWingsInFirstPerson", true);
            milkyGlassSelfEnabled = getBoolean(properties, "milkyGlassSelfEnabled", true);
            droppedItemOutlineEnabled = getBoolean(properties, "droppedItemOutlineEnabled", true);

            puddleIntensity = getFloat(properties, "puddleIntensity", 1.05f, 0.2f, 1.6f);
            killIntensity = getFloat(properties, "killIntensity", 1.12f, 0.35f, 1.7f);
            wingScale = getFloat(properties, "wingScale", 1.16f, 0.55f, 1.8f);
            starDensity = getFloat(properties, "starDensity", 1.30f, 0.2f, 1.6f);
            starIntensity = getFloat(properties, "starIntensity", 1.25f, 0.25f, 1.8f);
            starSize = getFloat(properties, "starSize", 1.25f, 0.5f, 1.8f);
            mistIntensity = getFloat(properties, "mistIntensity", 1.15f, 0.25f, 1.8f);
            mistRange = getFloat(properties, "mistRange", 1.0f, 0.65f, 1.5f);
            goldenTrailIntensity = getFloat(properties, "goldenTrailIntensity", 1.30f, 0.35f, 1.8f);
        } catch (IOException exception) {
            System.err.println("[Shrink] Could not load client config: " + exception.getMessage());
        }
    }

    public static void resetDefaults() {
        shrinkEnabled = true;
        puddlesEnabled = true;
        killAnimationEnabled = true;
        wingsEnabled = true;
        haloEnabled = true;
        worldSparksEnabled = true;
        groundMistEnabled = true;
        goldenSwingTrailEnabled = true;
        hideWingsInFirstPerson = true;
        milkyGlassSelfEnabled = true;
        droppedItemOutlineEnabled = true;

        puddleIntensity = 1.05f;
        killIntensity = 1.12f;
        wingScale = 1.16f;
        starDensity = 1.30f;
        starIntensity = 1.25f;
        starSize = 1.25f;
        mistIntensity = 1.15f;
        mistRange = 1.0f;
        goldenTrailIntensity = 1.30f;
        save();
    }

    public static void save() {
        Properties properties = new Properties();

        properties.setProperty("shrinkEnabled", Boolean.toString(shrinkEnabled));
        properties.setProperty("puddlesEnabled", Boolean.toString(puddlesEnabled));
        properties.setProperty("killAnimationEnabled", Boolean.toString(killAnimationEnabled));
        properties.setProperty("wingsEnabled", Boolean.toString(wingsEnabled));
        properties.setProperty("haloEnabled", Boolean.toString(haloEnabled));
        properties.setProperty("worldSparksEnabled", Boolean.toString(worldSparksEnabled));
        properties.setProperty("groundMistEnabled", Boolean.toString(groundMistEnabled));
        properties.setProperty("goldenSwingTrailEnabled", Boolean.toString(goldenSwingTrailEnabled));
        properties.setProperty("hideWingsInFirstPerson", Boolean.toString(hideWingsInFirstPerson));
        properties.setProperty("milkyGlassSelfEnabled", Boolean.toString(milkyGlassSelfEnabled));
        properties.setProperty("droppedItemOutlineEnabled", Boolean.toString(droppedItemOutlineEnabled));

        properties.setProperty("puddleIntensity", Float.toString(puddleIntensity));
        properties.setProperty("killIntensity", Float.toString(killIntensity));
        properties.setProperty("wingScale", Float.toString(wingScale));
        properties.setProperty("starDensity", Float.toString(starDensity));
        properties.setProperty("starIntensity", Float.toString(starIntensity));
        properties.setProperty("starSize", Float.toString(starSize));
        properties.setProperty("mistIntensity", Float.toString(mistIntensity));
        properties.setProperty("mistRange", Float.toString(mistRange));
        properties.setProperty("goldenTrailIntensity", Float.toString(goldenTrailIntensity));

        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                properties.store(writer, "Shrink client visual effects");
            }
        } catch (IOException exception) {
            System.err.println("[Shrink] Could not save client config: " + exception.getMessage());
        }
    }

    private static boolean getBoolean(Properties properties, String key, boolean fallback) {
        String value = properties.getProperty(key);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    private static float getFloat(
            Properties properties,
            String key,
            float fallback,
            float min,
            float max
    ) {
        try {
            return clamp(Float.parseFloat(properties.getProperty(key, Float.toString(fallback))), min, max);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
