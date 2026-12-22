# Shrink

Client-only Fabric mod for Minecraft 1.21.11. When the local player successfully
breaks a block, a textureless cube matching the block's map color shrinks toward
the block center and fades out over 400 ms.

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

    gradle --no-daemon build

The resulting mod jar is written to `build/libs/`. GitHub Actions performs the
same build for pushes to `main`, pull requests, and manual workflow dispatches.

## 1.21.11 rendering API note

Fabric API 0.141.1+1.21.11 does not provide the legacy
`WorldRenderEvents.AFTER_TRANSLUCENT` event or the old
`WorldRenderContext.camera()` accessor. This version uses
`WorldRenderEvents.END_MAIN`, which is invoked after translucent terrain and
before particles, and obtains the camera position through
`context.gameRenderer().getCamera().getPos()`.

The local player's break is detected by mixing into
`ClientPlayerInteractionManager.breakBlock`; it is not inferred from server
block-update packets.
