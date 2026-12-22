package dev.you.shrink;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** In-game control panel for every Shrink client-side visual effect. */
public final class ShrinkSettingsScreen extends Screen {
    private static final int PANEL_WIDTH = 540;
    private static final int PANEL_HEIGHT = 430;

    public ShrinkSettingsScreen() {
        super(Text.literal("Shrink Visual Settings"));
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(PANEL_WIDTH, this.width - 20);
        int left = (this.width - panelWidth) / 2;
        int columnGap = 10;
        int columnWidth = (panelWidth - 42 - columnGap) / 2;
        int xLeft = left + 16;
        int xRight = xLeft + columnWidth + columnGap;
        int top = (this.height - PANEL_HEIGHT) / 2;

        int toggleY = top + 56;
        int rowGap = 24;

        addToggle(xLeft, toggleY, columnWidth, "Block-Shrink", () -> ShrinkConfig.shrinkEnabled,
                value -> ShrinkConfig.shrinkEnabled = value);
        addToggle(xLeft, toggleY + rowGap, columnWidth, "Regenpfützen", () -> ShrinkConfig.puddlesEnabled,
                value -> ShrinkConfig.puddlesEnabled = value);
        addToggle(xLeft, toggleY + rowGap * 2, columnWidth, "Kill-Animation", () -> ShrinkConfig.killAnimationEnabled,
                value -> ShrinkConfig.killAnimationEnabled = value);
        addToggle(xLeft, toggleY + rowGap * 3, columnWidth, "Kristallflügel", () -> ShrinkConfig.wingsEnabled,
                value -> ShrinkConfig.wingsEnabled = value);
        addToggle(xLeft, toggleY + rowGap * 4, columnWidth, "Goldener Swing-Trail", () -> ShrinkConfig.goldenSwingTrailEnabled,
                value -> ShrinkConfig.goldenSwingTrailEnabled = value);
        addToggle(xLeft, toggleY + rowGap * 5, columnWidth, "Item-Glow (Boden)", () -> ShrinkConfig.droppedItemOutlineEnabled,
                value -> ShrinkConfig.droppedItemOutlineEnabled = value);

        addToggle(xRight, toggleY, columnWidth, "Halo", () -> ShrinkConfig.haloEnabled,
                value -> ShrinkConfig.haloEnabled = value);
        addToggle(xRight, toggleY + rowGap, columnWidth, "Goldene Lichtsterne", () -> ShrinkConfig.worldSparksEnabled,
                value -> ShrinkConfig.worldSparksEnabled = value);
        addToggle(xRight, toggleY + rowGap * 2, columnWidth, "Bodennebel", () -> ShrinkConfig.groundMistEnabled,
                value -> ShrinkConfig.groundMistEnabled = value);
        addToggle(xRight, toggleY + rowGap * 3, columnWidth, "Flügel in First Person aus",
                () -> ShrinkConfig.hideWingsInFirstPerson,
                value -> ShrinkConfig.hideWingsInFirstPerson = value);
        addToggle(xRight, toggleY + rowGap * 4, columnWidth, "Milchglas (nur du)",
                () -> ShrinkConfig.milkyGlassSelfEnabled,
                value -> ShrinkConfig.milkyGlassSelfEnabled = value);

        int sliderY = top + 230;
        int sliderGap = 25;
        addSlider(xLeft, sliderY, columnWidth, "Pfützenintensität",
                0.2f, 1.6f, ShrinkConfig.puddleIntensity, value -> ShrinkConfig.puddleIntensity = value);
        addSlider(xLeft, sliderY + sliderGap, columnWidth, "Sternmenge",
                0.2f, 1.6f, ShrinkConfig.starDensity, value -> ShrinkConfig.starDensity = value);
        addSlider(xLeft, sliderY + sliderGap * 2, columnWidth, "Sternhelligkeit",
                0.25f, 1.8f, ShrinkConfig.starIntensity, value -> ShrinkConfig.starIntensity = value);
        addSlider(xLeft, sliderY + sliderGap * 3, columnWidth, "Nebelstärke",
                0.25f, 1.8f, ShrinkConfig.mistIntensity, value -> ShrinkConfig.mistIntensity = value);

        addSlider(xRight, sliderY, columnWidth, "Flügelgröße",
                0.55f, 1.8f, ShrinkConfig.wingScale, value -> ShrinkConfig.wingScale = value);
        addSlider(xRight, sliderY + sliderGap, columnWidth, "Swing-Trail-Glow",
                0.35f, 1.8f, ShrinkConfig.goldenTrailIntensity, value -> ShrinkConfig.goldenTrailIntensity = value);
        addSlider(xRight, sliderY + sliderGap * 2, columnWidth, "Kill-Effekt",
                0.35f, 1.7f, ShrinkConfig.killIntensity, value -> ShrinkConfig.killIntensity = value);
        addSlider(xRight, sliderY + sliderGap * 3, columnWidth, "Sternengröße",
                0.5f, 1.8f, ShrinkConfig.starSize, value -> ShrinkConfig.starSize = value);
        addSlider(xRight, sliderY + sliderGap * 4, columnWidth, "Nebelradius",
                0.65f, 1.5f, ShrinkConfig.mistRange, value -> ShrinkConfig.mistRange = value);

        int bottomY = top + PANEL_HEIGHT - 34;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Standardwerte"), button -> {
            ShrinkConfig.resetDefaults();
            this.clearAndInit();
        }).dimensions(xLeft, bottomY, columnWidth, 22).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Schließen"), button -> close())
                .dimensions(xRight, bottomY, columnWidth, 22).build());
    }

    private void addToggle(
            int x,
            int y,
            int width,
            String label,
            BooleanSupplier getter,
            Consumer<Boolean> setter
    ) {
        ButtonWidget widget = ButtonWidget.builder(toggleText(label, getter.getAsBoolean()), button -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            button.setMessage(toggleText(label, next));
            ShrinkConfig.save();
        }).dimensions(x, y, width, 22).build();

        this.addDrawableChild(widget);
    }

    private void addSlider(
            int x,
            int y,
            int width,
            String label,
            float min,
            float max,
            float initial,
            FloatConsumer setter
    ) {
        this.addDrawableChild(new ConfigSlider(
                x, y, width, 22, label, min, max, initial, setter
        ));
    }

    private static Text toggleText(String label, boolean enabled) {
        return Text.literal(label + ": " + (enabled ? "AN" : "AUS"));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        this.renderBackground(context, mouseX, mouseY, deltaTicks);

        int panelWidth = Math.min(PANEL_WIDTH, this.width - 20);
        int left = (this.width - panelWidth) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        int right = left + panelWidth;
        int bottom = top + PANEL_HEIGHT;

        // Dark translucent panel with a restrained warm accent line.
        context.fill(left, top, right, bottom, 0xE8101722);
        context.fill(left, top, right, top + 3, 0xFFFFD16A);
        context.fill(left, top + 3, left + 2, bottom, 0xFF66C7E8);
        context.fill(right - 2, top + 3, right, bottom, 0xFF66C7E8);
        context.fill(left + 16, top + 211, right - 16, top + 212, 0x5577C7E8);
        context.fill(left + 1, top + 1, right - 1, bottom - 1, 0x601C2A3A);

        context.drawCenteredTextWithShadow(
                this.textRenderer,
                Text.literal("SHRINK  ✦  CELESTIAL COSMETICS"),
                this.width / 2,
                top + 14,
                0xFFFFE2A3
        );
        context.drawText(
                this.textRenderer,
                Text.literal("EFFEKTE  ·  AN / AUS"),
                left + 16,
                top + 43,
                0xFFB7D9E8,
                false
        );
        context.drawText(
                this.textRenderer,
                Text.literal("FEINABSTIMMUNG"),
                left + 16,
                top + 214,
                0xFFB7D9E8,
                false
        );
        context.drawCenteredTextWithShadow(
                this.textRenderer,
                Text.literal("Menü: Rechte Umschalttaste  ·  Speichert automatisch"),
                this.width / 2,
                bottom - 52,
                0xFF9BAEC1
        );

        super.render(context, mouseX, mouseY, deltaTicks);
    }

    @Override
    public void removed() {
        ShrinkConfig.save();
        super.removed();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private interface FloatConsumer {
        void accept(float value);
    }

    private static final class ConfigSlider extends SliderWidget {
        private final String label;
        private final float min;
        private final float max;
        private final FloatConsumer setter;

        private ConfigSlider(
                int x,
                int y,
                int width,
                int height,
                String label,
                float min,
                float max,
                float initial,
                FloatConsumer setter
        ) {
            super(
                    x,
                    y,
                    width,
                    height,
                    Text.literal(label),
                    normalize(initial, min, max)
            );
            this.label = label;
            this.min = min;
            this.max = max;
            this.setter = setter;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (label == null) {
                setMessage(Text.literal(""));
                return;
            }

            float actual = (float) (min + value * (max - min));
            setMessage(Text.literal(label + ": " + Math.round(actual * 100.0f) + "%"));
        }

        @Override
        protected void applyValue() {
            if (setter != null) {
                setter.accept((float) (min + value * (max - min)));
            }
        }

        private static double normalize(float value, float min, float max) {
            if (max <= min) {
                return 0.0;
            }
            return Math.max(0.0, Math.min(1.0, (value - min) / (max - min)));
        }
    }
}
