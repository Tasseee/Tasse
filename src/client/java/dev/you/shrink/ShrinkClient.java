package dev.you.shrink;

import dev.you.shrink.mixin.RenderLayersAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public final class ShrinkClient implements ClientModInitializer {
    public static final BreakTracker BREAK_TRACKER = new BreakTracker();
    private static KeyBinding menuKey;

    /*
     * Six faces, four vertices per face. The cube is centered at the origin;
     * the matrix stack translates it to the block center and scales it down.
     */
    private static final float[][] CUBE_FACES = {
            // -Z
            {-0.5f, -0.5f, -0.5f,  -0.5f,  0.5f, -0.5f,
              0.5f,  0.5f, -0.5f,   0.5f, -0.5f, -0.5f},
            // +Z
            {-0.5f, -0.5f,  0.5f,   0.5f, -0.5f,  0.5f,
              0.5f,  0.5f,  0.5f,  -0.5f,  0.5f,  0.5f},
            // -X
            {-0.5f, -0.5f, -0.5f,  -0.5f, -0.5f,  0.5f,
             -0.5f,  0.5f,  0.5f,  -0.5f,  0.5f, -0.5f},
            // +X
            { 0.5f, -0.5f, -0.5f,   0.5f,  0.5f, -0.5f,
              0.5f,  0.5f,  0.5f,   0.5f, -0.5f,  0.5f},
            // -Y
            {-0.5f, -0.5f, -0.5f,   0.5f, -0.5f, -0.5f,
              0.5f, -0.5f,  0.5f,  -0.5f, -0.5f,  0.5f},
            // +Y
            {-0.5f,  0.5f, -0.5f,  -0.5f,  0.5f,  0.5f,
              0.5f,  0.5f,  0.5f,   0.5f,  0.5f, -0.5f}
    };

    @Override
    public void onInitializeClient() {
        /*
         * Fabric API 0.141.1 for 1.21.11 no longer exposes AFTER_TRANSLUCENT.
         * END_MAIN runs after translucent terrain and before particles, which
         * is the closest supported drawing point for this effect.
         */
        ShrinkConfig.load();

        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.shrink.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                KeyBinding.Category.create(Identifier.of("shrink", "general"))
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (menuKey.wasPressed()) {
                if (client.currentScreen instanceof ShrinkSettingsScreen) {
                    client.setScreen(null);
                } else if (client.currentScreen == null) {
                    client.setScreen(new ShrinkSettingsScreen());
                }
            }
        });

        KillAnimation.initializeHud();
        WorldRenderEvents.END_MAIN.register(context -> {
            if (ShrinkConfig.shrinkEnabled) {
                renderBrokenBlocks(context);
            }
            if (ShrinkConfig.puddlesEnabled) {
                PuddleRenderer.render(context);
            }
            if (ShrinkConfig.killAnimationEnabled) {
                KillAnimation.render(context);
            }
            if (ShrinkConfig.wingsEnabled || ShrinkConfig.haloEnabled) {
                WingRenderer.render(context);
            }
            WorldSparks.render(context);
            SwingTrail.render(context);
            GroundMist.render(context);
        });
    }

    private static void renderBrokenBlocks(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null) {
            BREAK_TRACKER.clear();
            return;
        }

        long now = System.nanoTime();
        List<BreakTracker.BreakAnimation> animations =
                BREAK_TRACKER.getActiveAnimations(now);

        if (animations.isEmpty()) {
            return;
        }

        /*
         * The 1.21.11 WorldRenderContext no longer has camera(). The equivalent
         * camera is exposed by its GameRenderer; coordinates below are still
         * converted to camera-relative positions before submitting vertices.
         */
        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = context.matrices();
        VertexConsumer consumer = context.consumers().getBuffer(
                RenderLayersAccessor.shrink$getDebugFilledBox()
        );

        for (BreakTracker.BreakAnimation animation : animations) {
            float progress = Math.min(
                    1.0f,
                    (now - animation.startedAtNanos())
                            / (float) BreakTracker.ANIMATION_DURATION_NANOS
            );

            float scale = 1.0f - progress;
            float alpha = scale;

            if (scale <= 0.0f) {
                continue;
            }

            float red = ((animation.rgb() >> 16) & 0xFF) / 255.0f;
            float green = ((animation.rgb() >> 8) & 0xFF) / 255.0f;
            float blue = (animation.rgb() & 0xFF) / 255.0f;

            matrices.push();
            matrices.translate(
                    animation.pos().getX() - cameraPos.x + 0.5,
                    animation.pos().getY() - cameraPos.y + 0.5,
                    animation.pos().getZ() - cameraPos.z + 0.5
            );
            matrices.scale(scale, scale, scale);

            drawCube(consumer, matrices.peek(), red, green, blue, alpha);
            matrices.pop();
        }
    }

    private static void drawCube(
            VertexConsumer consumer,
            MatrixStack.Entry matrix,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        for (float[] face : CUBE_FACES) {
            for (int vertex = 0; vertex < face.length; vertex += 3) {
                consumer.vertex(matrix, face[vertex], face[vertex + 1], face[vertex + 2])
                        .color(red, green, blue, alpha);
            }
        }
    }
}
