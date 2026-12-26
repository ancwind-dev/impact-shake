package impactshake;

import zombie.iso.IsoCamera;
import zombie.iso.PlayerCamera;

/**
 * What the methods the agent adds to zombie.iso.IsoCamera do. They are visible to Lua as
 * IsoCamera.setShakeOffset(playerIndex, x, y) and so on, because IsoCamera is exposed to Lua.
 *
 * PlayerCamera.deferedX/deferedY is an offset in tiles that the renderer adds to the camera centre.
 * The game only reads it and never writes it, so it is free for shake, for us and for other mods.
 *
 * Our shake is a share of its own on top of whatever others put there:
 * - A new share waits here until the game's next camera update, PlayerCamera.center(). The update puts the
 *   offset into the position the world is drawn at, while characters are drawn with deferedX/Y itself. If it
 *   changed between two updates, characters would slide over the ground until the next one (pzopt's "Fixed
 *   simulation interval" updates the camera only on some frames).
 * - The share is taken out again before center(): at the start of PlayerCamera.update(), and right before the
 *   direct calls to center() (the game makes one every frame, see Agent.CENTER_CALLERS). Other mods that move
 *   the camera hook center() (SMB SHADOW's smooth follow and breathing): they must find the value they left.
 *   With our shake still in it they take the sum for their new base, and the camera drifts away for good.
 *
 * The hooks sit in PlayerCamera and not in IsoCamera.update()/updateAll(): in normal play IsoPlayer calls
 * PlayerCamera.update() itself, IsoCamera's two only run while paused or dead.
 */
public final class CameraHooks {
    /** Raised when the Lua side needs something new from the agent. */
    public static final int VERSION = 4;

    private static final int MAX_PLAYERS = 4;

    /** Our share in one player's camera. Lua and the camera updates all run on the game thread. */
    private static final class Share {
        float x, y;             // what Lua asked for
        PlayerCamera in;        // the camera that holds our share now, null = none does
        float othersX, othersY; // its offset without our share
        float totalX, totalY;   // its offset with our share, as we left it

        void takeOut() {
            if (in == null) {
                return;
            }
            // Untouched since: put back the exact value (no rounding drift). Moved by someone: keep their move.
            in.deferedX = in.deferedX == totalX ? othersX : in.deferedX - (totalX - othersX);
            in.deferedY = in.deferedY == totalY ? othersY : in.deferedY - (totalY - othersY);
            in = null;
        }

        void putInto(PlayerCamera camera) {
            takeOut(); // still in there when a caller the agent does not know calls center()
            if (x == 0.0f && y == 0.0f) {
                return; // no shake: the offset is left alone
            }
            othersX = camera.deferedX;
            othersY = camera.deferedY;
            totalX = othersX + x;
            totalY = othersY + y;
            camera.deferedX = totalX;
            camera.deferedY = totalY;
            in = camera;
        }
    }

    private static final Share[] shares = {new Share(), new Share(), new Share(), new Share()};

    private CameraHooks() {
    }

    /** The share of a camera in use, null for any other PlayerCamera (the renderer's copies). */
    private static Share shareOf(PlayerCamera camera) {
        int i = camera.playerIndex;
        return i >= 0 && i < MAX_PLAYERS && camera == IsoCamera.cameras[i] ? shares[i] : null;
    }

    /** Called by the agent's patch at the start of PlayerCamera.update() and before direct calls to center(). */
    public static void beforeUpdate(PlayerCamera camera) {
        Share share = shareOf(camera);
        if (share != null) {
            share.takeOut();
        }
    }

    /** Called by the agent's patch at the start of PlayerCamera.center(). */
    public static void beforeCenter(PlayerCamera camera) {
        Share share = shareOf(camera);
        if (share != null) {
            share.putInto(camera);
        }
    }

    public static int getImpactShakeVersion() {
        return VERSION;
    }

    private static boolean isPlayer(int playerIndex) {
        return playerIndex >= 0 && playerIndex < MAX_PLAYERS && IsoCamera.cameras[playerIndex] != null;
    }

    /** Our shake as last set, also when the camera has not taken it yet. Other mods' offset is not in it. */
    public static float getShakeOffsetX(int playerIndex) {
        return isPlayer(playerIndex) ? shares[playerIndex].x : 0.0f;
    }

    public static float getShakeOffsetY(int playerIndex) {
        return isPlayer(playerIndex) ? shares[playerIndex].y : 0.0f;
    }

    /** Shakes the camera by x, y tiles from its next update on; 0, 0 ends the shake. */
    public static void setShakeOffset(int playerIndex, float x, float y) {
        if (!isPlayer(playerIndex) || !Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        Share share = shares[playerIndex];
        share.x = x;
        share.y = y;
        if (!Agent.cameraHooked) { // nobody would pick it up: set it now, right for a camera updated every frame
            share.putInto(IsoCamera.cameras[playerIndex]);
        }
    }

    // The names the old Viewbob Java patch had (player 0 only), so Viewbob's Lua can use this too. This is
    // the plain offset, another mod's: our shake is not in what it reads and stays when it writes.

    public static float GetDeferedX() {
        Share share = shares[0];
        PlayerCamera camera = IsoCamera.cameras[0];
        return share.in == camera ? camera.deferedX - (share.totalX - share.othersX) : camera.deferedX;
    }

    public static float GetDeferedY() {
        Share share = shares[0];
        PlayerCamera camera = IsoCamera.cameras[0];
        return share.in == camera ? camera.deferedY - (share.totalY - share.othersY) : camera.deferedY;
    }

    public static void SetDeferedXY(float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        Share share = shares[0];
        PlayerCamera camera = IsoCamera.cameras[0];
        boolean shaking = share.in == camera;
        camera.deferedX = shaking ? x + (share.totalX - share.othersX) : x;
        camera.deferedY = shaking ? y + (share.totalY - share.othersY) : y;
    }
}
