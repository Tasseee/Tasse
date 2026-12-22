# Shrink

A client-only Fabric cosmetics mod for Minecraft 1.21.11 with a coordinated celestial visual theme.

## Effects

- Original block models and atlas textures shrink toward their exact center when the local player breaks a block.
- Layered feather wings with a gentle flap animation and a bright multi-ring golden halo.
- Larger golden star motes with long, fading light trails.
- A weapon-aware golden swing arc with layered molten-gold glow, a fine bright core and moving star glints.
- Rain puddles with stronger sky-tinted reflections and expanding ripples.
- Four drifting layers of soft ground mist.
- A custom remote-player skin-fragment effect on death.

All effects are client-side. The in-game settings panel opens with **Right Shift** and saves changes to `.minecraft/config/shrink-client.properties`. The golden swing trail has its own enable toggle and glow-intensity slider.

## Fixed toolchain

- Minecraft 1.21.11
- Yarn 1.21.11+build.4
- Fabric Loader 0.18.4
- Fabric API 0.141.1+1.21.11
- Fabric Loom 1.14-SNAPSHOT
- Gradle 9.4.1
- Java 21

## Build

Run:

    gradle --no-daemon clean build

The resulting mod jar is written to `build/libs/`. GitHub Actions performs the same build for pushes to `main`, pull requests, and manual workflow dispatches.

## Rendering

All world effects share one Fabric `WorldRenderEvents.END_MAIN` callback. The block-shrink effect uses Fabric's contextual block renderer so the original baked model, block atlas texture, and biome tint remain intact.
