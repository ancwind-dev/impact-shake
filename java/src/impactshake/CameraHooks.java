package impactshake;

import zombie.iso.IsoCamera;
import zombie.iso.PlayerCamera;

/**
 * What the methods the agent adds to zombie.iso.IsoCamera do. They are visible to Lua as
 * IsoCamera.getShakeOffsetX(playerIndex) and so on, because IsoCamera is exposed to Lua.
 *
 * PlayerCamera.deferedX/deferedY is an offset in tiles that the renderer adds to the camera centre.
 * The game only reads it and never writes it, so it is free for shake.
 */
public final class CameraHooks {
    /** Raised when the Lua side needs something new from the agent. */
    public static final int VERSION = 1;

    private CameraHooks() {
    }

    public static int getImpactShakeVersion() {
        return VERSION;
    }

    private static PlayerCamera camera(int playerIndex) {
        if (playerIndex < 0 || playerIndex >= IsoCamera.cameras.length) {
            return null;
        }
        return IsoCamera.cameras[playerIndex];
    }

    public static float getShakeOffsetX(int playerIndex) {
        PlayerCamera camera = camera(playerIndex);
        return camera == null ? 0.0f : camera.deferedX;
    }

    public static float getShakeOffsetY(int playerIndex) {
        PlayerCamera camera = camera(playerIndex);
        return camera == null ? 0.0f : camera.deferedY;
    }

    public static void setShakeOffset(int playerIndex, float x, float y) {
        PlayerCamera camera = camera(playerIndex);
        if (camera == null || !Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        camera.deferedX = x;
        camera.deferedY = y;
    }

    // The names the old Viewbob Java patch had (player 0 only), so Viewbob's Lua can use this too.

    public static float GetDeferedX() {
        return getShakeOffsetX(0);
    }

    public static float GetDeferedY() {
        return getShakeOffsetY(0);
    }

    public static void SetDeferedXY(float x, float y) {
        setShakeOffset(0, x, y);
    }
}
