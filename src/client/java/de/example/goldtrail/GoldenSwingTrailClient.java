package de.example.goldtrail;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;

public final class GoldenSwingTrailClient
        implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        WorldRenderEvents.AFTER_ENTITIES.register(
                GoldenTrailRenderer::render
        );
    }
}
