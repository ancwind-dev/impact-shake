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
 * - A new share waits here until the game's next camera update, PlayerCamera.center(), and goes in right before
 *   that uses the offset (pzopt's "Whole pixels" sets the offset to 0 at its start). The update puts the
 *   offset into the position the world is drawn at, while characters are drawn with deferedX/Y itself. If it
 *   changed between two updates, characters would slide over the ground until the next one (pzopt's "Fixed
 *   simulation interval" updates the camera only on some frames).
 * - The share is taken out again before center(): at the start of PlayerCamera.update(), and right before the
 *   direct calls to center() (the game makes one every frame, see Agent.CENTER_CALLERS). Other mods that move
 *   the camera hook center() (SMB SHADOW's smooth follow and breathing): they must find the value they left.
 *   With our shake still in it they take the sum for their new base, and the camera drifts away for good.
 * - pzopt's "Extra frames" saves the offset before a drawn frame and writes it back after it. It gets and sets
 *   the offset without our share (getPlainX and so on), or it would bring an old shake back.
 *
 * The hooks sit in PlayerCamera and not in IsoCamera.update()/updateAll(): in normal play IsoPlayer calls
 * PlayerCamera.update() itself, IsoCamera's two only run while paused or dead.
 */
public final class CameraHooks {
    /** Raised when the Lua side needs something new from the agent. */
    public static final int VERSION = 5;

    private static final int MAX_PLAYERS = 4;

    /** Our share in one player's camera. Lua and the camera updates all run on the game thread. */
    private static final class Share {
        float x, y;             // what Lua asked for
        PlayerCamera in;        // the camera that holds our share now, null = none does
        float inX, inY;         // our share in it (x, y may be newer)
        float othersX, othersY; // its offset without our share
        float totalX, totalY;   // its offset with our share, as we left it

        void takeOut() {
            if (in == null) {
                return;
            }
            in.deferedX = plainX();
            in.deferedY = plainY();
            in = null;
        }

        // The offset without our share, while it is in. Untouched since we put it in: the exact value (no
        // rounding drift). Moved by someone: with their move.

        float plainX() {
            return in.deferedX == totalX ? othersX : in.deferedX - inX;
        }

        float plainY() {
            return in.deferedY == totalY ? othersY : in.deferedY - inY;
        }

        void setPlainX(float value) {
            othersX = value;
            in.deferedX = totalX = value + inX;
        }

        void setPlainY(float value) {
            othersY = value;
            in.deferedY = totalY = value + inY;
        }

        void putInto(PlayerCamera camera) {
            takeOut(); // still in there when a caller the agent does not know calls center()
            if (x == 0.0f && y == 0.0f) {
                return; // no shake: the offset is left alone
            }
            in = camera;
            inX = x;
            inY = y;
            setPlainX(camera.deferedX);
            setPlainY(camera.deferedY);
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

    /** The share that is in this camera now, null if none is. */
    private static Share shareIn(PlayerCamera camera) {
        Share share = shareOf(camera);
        return share != null && share.in == camera ? share : null;
    }

    /** Called by the agent's patch at the start of PlayerCamera.update() and center(), and before direct calls to center(). */
    public static void beforeUpdate(PlayerCamera camera) {
        Share share = shareOf(camera);
        if (share != null) {
            share.takeOut();
        }
    }

    /** Called by the agent's patch in PlayerCamera.center(), right before it uses the offset. */
    public static void beforeCenter(PlayerCamera camera) {
        Share share = shareOf(camera);
        if (share != null) {
            share.putInto(camera);
        }
    }

    // In place of camera.deferedX/Y in Agent.OFFSET_SAVER: the offset without our shake, which stays in when it is set.

    public static float getPlainX(PlayerCamera camera) {
        Share share = shareIn(camera);
        return share != null ? share.plainX() : camera.deferedX;
    }

    public static float getPlainY(PlayerCamera camera) {
        Share share = shareIn(camera);
        return share != null ? share.plainY() : camera.deferedY;
    }

    public static void setPlainX(PlayerCamera camera, float value) {
        Share share = shareIn(camera);
        if (share != null) {
            share.setPlainX(value);
        } else {
            camera.deferedX = value;
        }
    }

    public static void setPlainY(PlayerCamera camera, float value) {
        Share share = shareIn(camera);
        if (share != null) {
            share.setPlainY(value);
        } else {
            camera.deferedY = value;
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
        return getPlainX(IsoCamera.cameras[0]);
    }

    public static float GetDeferedY() {
        return getPlainY(IsoCamera.cameras[0]);
    }

    public static void SetDeferedXY(float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        setPlainX(IsoCamera.cameras[0], x);
        setPlainY(IsoCamera.cameras[0], y);
    }
}
