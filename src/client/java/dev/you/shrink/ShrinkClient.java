package dev.you.shrink;

import de.example.goldtrail.GoldenTrailRenderer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.renderer.v1.render.FabricBlockRenderManager;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public final class ShrinkClient implements ClientModInitializer {
    public static final BreakTracker BREAK_TRACKER = new BreakTracker();
    private static KeyBinding menuKey;

    @Override
    public void onInitializeClient() {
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

        // One world-render listener owns every visual. No renderer registers another one.
        WorldRenderEvents.END_MAIN.register(context -> {
            if (ShrinkConfig.shrinkEnabled) {
                renderBrokenBlocks(context);
            } else {
                BREAK_TRACKER.clear();
            }

            if (ShrinkConfig.puddlesEnabled) {
                PuddleRenderer.render(context);
            }

            KillAnimation.render(context);

            if (ShrinkConfig.wingsEnabled || ShrinkConfig.haloEnabled) {
                WingRenderer.render(context);
            }

            WorldSparks.render(context);
            GroundMist.render(context);
            GoldenTrailRenderer.render(context);
        });
    }

    /**
     * Renders the captured blockstate through Fabric's actual block model renderer.
     * That preserves the block atlas texture, model shape and tint instead of
     * replacing every block with a generic colored cube.
     */
    private static void renderBrokenBlocks(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null || client.player == null) {
            BREAK_TRACKER.clear();
            return;
        }

        long now = System.nanoTime();
        List<BreakTracker.BreakAnimation> animations =
                BREAK_TRACKER.getActiveAnimations(now);

        if (animations.isEmpty()) {
            return;
        }

        Vec3d cameraPos = context.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = context.matrices();
        FabricBlockRenderManager blockRenderer =
                (FabricBlockRenderManager) client.getBlockRenderManager();

        for (BreakTracker.BreakAnimation animation : animations) {
            float progress = Math.min(
                    1.0f,
                    (now - animation.startedAtNanos())
                            / (float) BreakTracker.ANIMATION_DURATION_NANOS
            );

            // Smooth cubic ease: scale remains centered and collapses to zero.
            float remaining = 1.0f - progress;
            float eased = remaining * remaining * (3.0f - 2.0f * remaining);
            float wobble = 1.0f + 0.075f * (float) Math.sin(progress * Math.PI * 4.0f)
                    * (1.0f - progress);
            float scale = 0.012f + 0.988f * eased * wobble;

            BlockPos pos = animation.pos();
            matrices.push();

            // Translate to block origin, then scale around the exact 0.5/0.5/0.5 center.
            matrices.translate(
                    pos.getX() - cameraPos.x,
                    pos.getY() - cameraPos.y,
                    pos.getZ() - cameraPos.z
            );
            matrices.translate(0.5, 0.5, 0.5);
            matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(progress * 82.0f));
            matrices.scale(scale, scale * (1.0f - progress * 0.08f), scale);
            matrices.translate(-0.5, -0.5, -0.5);

            int light = WorldRenderer.getLightmapCoordinates(client.world, pos);

            // Fabric's contextual overload retains biome/block tint and multi-layer models.
            blockRenderer.renderBlockAsEntity(
                    animation.state(),
                    matrices,
                    context.consumers(),
                    light,
                    OverlayTexture.DEFAULT_UV,
                    client.world,
                    pos
            );

            matrices.pop();
        }
    }
}
