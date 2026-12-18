package impactshake;

import zombie.iso.IsoCamera;
import zombie.iso.PlayerCamera;

/**
 * What the methods the agent adds to zombie.iso.IsoCamera do. They are visible to Lua as
 * IsoCamera.getShakeOffsetX(playerIndex) and so on, because IsoCamera is exposed to Lua.
 *
 * PlayerCamera.deferedX/deferedY is an offset in tiles that the renderer adds to the camera centre.
 * The game only reads it and never writes it, so it is free for shake.
 *
 * A new offset is kept here until the game's next camera update (see {@link #beforeCenter}). The update
 * puts the offset into the position the world is drawn at, while characters are drawn with deferedX/Y
 * itself. If it changed between two updates, characters would slide over the ground until the next one.
 * The stock game updates the camera every frame, but pzopt's "Fixed simulation interval" does so only on
 * some frames.
 *
 * The update is PlayerCamera.center(), not IsoCamera.update()/updateAll(): in normal play IsoPlayer calls
 * PlayerCamera.update() itself, IsoCamera's two only run while paused or dead.
 */
public final class CameraHooks {
    /** Raised when the Lua side needs something new from the agent. */
    public static final int VERSION = 3;

    // Offsets set since the last camera update. Lua and the camera update both run on the game thread.
    private static final int MAX_PLAYERS = 4;
    private static final boolean[] pending = new boolean[MAX_PLAYERS];
    private static final float[] pendingX = new float[MAX_PLAYERS];
    private static final float[] pendingY = new float[MAX_PLAYERS];

    private CameraHooks() {
    }

    /** Called by the agent's patch at the start of PlayerCamera.center(). */
    public static void beforeCenter(PlayerCamera camera) {
        int i = camera.playerIndex;
        if (i >= 0 && i < MAX_PLAYERS && pending[i] && camera == IsoCamera.cameras[i]) {
            pending[i] = false;
            camera.deferedX = pendingX[i];
            camera.deferedY = pendingY[i];
        }
    }

    public static int getImpactShakeVersion() {
        return VERSION;
    }

    private static PlayerCamera camera(int playerIndex) {
        if (playerIndex < 0 || playerIndex >= MAX_PLAYERS) {
            return null;
        }
        return IsoCamera.cameras[playerIndex];
    }

    /** The offset last set, also when the camera has not taken it yet. */
    public static float getShakeOffsetX(int playerIndex) {
        PlayerCamera camera = camera(playerIndex);
        if (camera == null) {
            return 0.0f;
        }
        return pending[playerIndex] ? pendingX[playerIndex] : camera.deferedX;
    }

    public static float getShakeOffsetY(int playerIndex) {
        PlayerCamera camera = camera(playerIndex);
        if (camera == null) {
            return 0.0f;
        }
        return pending[playerIndex] ? pendingY[playerIndex] : camera.deferedY;
    }

    /** Moves the camera from its next update on. */
    public static void setShakeOffset(int playerIndex, float x, float y) {
        PlayerCamera camera = camera(playerIndex);
        if (camera == null || !Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        if (!Agent.centerHooked) { // nobody would pick it up: set it now, right for a camera updated every frame
            camera.deferedX = x;
            camera.deferedY = y;
            return;
        }
        pendingX[playerIndex] = x;
        pendingY[playerIndex] = y;
        pending[playerIndex] = true;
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
