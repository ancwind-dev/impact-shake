import se.krka.kahlua.converter.KahluaConverterManager;
import se.krka.kahlua.integration.LuaCaller;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.integration.expose.LuaJavaClassExposer;
import se.krka.kahlua.j2se.J2SEPlatform;
import se.krka.kahlua.luaj.compiler.LuaCompiler;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaThread;
import se.krka.kahlua.vm.LuaClosure;
import zombie.Lua.KahluaNumberConverter;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCamera;
import zombie.iso.PlayerCamera;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.classfile.Instruction;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Run by build.ps1 with the agent: java -javaagent:build/impactshake-agent.jar -cp projectzomboid.jar AgentTest.java
 * Checks that IsoCamera got the methods and that Lua (the game's Kahlua, the game's number converter)
 * can call them and moves the camera offset.
 */
public class AgentTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static LuaClosure lua(KahluaTable env, String code) throws Exception {
        return LuaCompiler.loadstring(code, "AgentTest", env);
    }

    static void call(LuaClosure closure, KahluaThread thread, KahluaConverterManager converters) {
        LuaReturn result = new LuaCaller(converters).protectedCall(thread, closure);
        if (!result.isSuccess()) throw new AssertionError("Lua: " + result.getErrorString() + " " + result.getLuaStackTrace());
    }

    /** The camera update of normal play, as IsoPlayer does it. It may fail after center(): there is no game here. */
    static void playerUpdate(int index) {
        try { IsoCamera.cameras[index].update(); } catch (NullPointerException noGame) { }
    }

    /** In the game's own code: IsoPlayer updates the camera through PlayerCamera.update(), and that calls center(). */
    static void checkGameCallsUpdate() throws Exception {
        check(calls("zombie/characters/IsoPlayer", null, "update"), "IsoPlayer no longer calls PlayerCamera.update(): find the new camera update");
        check(calls("zombie/iso/PlayerCamera", "update", "center"), "PlayerCamera.update() no longer calls center()");
    }

    /** The point of it all: after the game's camera update the position the world is drawn at (offX/offY) has moved. */
    static void checkPositionMoves() throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object player = ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(IsoPlayer.class); // no game: a bare object will do
        Field followed = IsoCamera.class.getDeclaredField("isoCameraGameCharacter");
        followed.setAccessible(true);
        Method setOffset = IsoCamera.class.getMethod("setShakeOffset", int.class, float.class, float.class);
        PlayerCamera camera = IsoCamera.cameras[0];
        followed.set(null, player);
        try {
            playerUpdate(0);
            float x = camera.offX, y = camera.offY;
            setOffset.invoke(null, 0, 0.5f, 0f);
            playerUpdate(0);
            check(Math.abs(camera.offX - x) > 1 && Math.abs(camera.offY - y) > 1, "the camera position did not move with the offset");
            setOffset.invoke(null, 0, 0f, 0f);
            playerUpdate(0);
            check(camera.offX == x && camera.offY == y, "the camera position did not come back");
        } finally {
            followed.set(null, null);
        }
    }

    /**
     * Next to a mod that moves the camera the way SMB SHADOW (0.4.5) does: at the start of center(), before
     * our hook, and if the offset is not the one it left it takes the whole offset for its new base.
     */
    static void checkOtherCameraMod() throws Exception {
        Method takeOut = Class.forName("impactshake.CameraHooks").getMethod("beforeUpdate", PlayerCamera.class);
        Method setOffset = IsoCamera.class.getMethod("setShakeOffset", int.class, float.class, float.class);
        PlayerCamera camera = IsoCamera.cameras[0];
        float base = 0, applied = camera.deferedX, x = 0;
        for (int frame = 0; frame < 6000; frame++) {
            boolean shaking = frame % 180 < 40;
            float shake = shaking ? (float) Math.sin(frame * 0.8) * 0.3f : 0f;
            takeOut.invoke(null, camera); // what update() does before center()
            if (camera.deferedX != applied) base = camera.deferedX;
            x = -0.3f + 0.05f * (float) Math.sin(frame * 0.03);
            camera.deferedX = applied = base + x;
            camera.center();
            check(Math.abs(camera.deferedX - (x + (float) lastShake)) < 1e-4, "frame " + frame + ": camera at " + camera.deferedX + ", expected " + (x + lastShake));
            setOffset.invoke(null, 0, shake, 0f);
            lastShake = shake;
        }
        check(base == 0f, "the other mod's base moved to " + base);
        camera.deferedX = 0f;
    }
    private static double lastShake;

    /**
     * Every class in the game jar that calls center() without update() is known to the agent, and takes our
     * shake out before each such call. The game makes one of these calls every frame.
     */
    static void checkDirectCalls() throws Exception {
        Class<?> agent = Class.forName("impactshake.Agent");
        Field known = agent.getDeclaredField("CENTER_CALLERS");
        known.setAccessible(true);
        Method patch = agent.getDeclaredMethod("patchCenterCalls", byte[].class);
        patch.setAccessible(true);
        int callers = 0;
        try (ZipFile jar = new ZipFile(Path.of(PlayerCamera.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toFile())) {
            for (ZipEntry entry : Collections.list(jar.entries())) {
                if (!entry.getName().endsWith(".class") || entry.getName().equals("zombie/iso/PlayerCamera.class")) continue;
                byte[] bytes;
                try (InputStream in = jar.getInputStream(entry)) { bytes = in.readAllBytes(); }
                if (!new String(bytes, StandardCharsets.ISO_8859_1).contains("zombie/iso/PlayerCamera") || centerCalls(bytes, false) == 0) continue;
                String name = entry.getName().replace(".class", "");
                check(((Set<?>) known.get(null)).contains(name), name + " calls PlayerCamera.center(): add it to Agent.CENTER_CALLERS");
                check(centerCalls((byte[]) patch.invoke(null, (Object) bytes), true) == centerCalls(bytes, false), name + ": a call to center() without our hook");
                Class.forName(name.replace('/', '.'), false, AgentTest.class.getClassLoader()).getDeclaredMethods(); // the patched class loads
                callers++;
            }
        }
        check(callers >= 2, "direct calls to PlayerCamera.center() not found: look at how the game centres the camera now");
    }

    /** Calls to PlayerCamera.center() in a class, or only those with CameraHooks.beforeUpdate right before them. */
    static int centerCalls(byte[] bytes, boolean hookedOnly) {
        int count = 0;
        for (MethodModel m : ClassFile.of().parse(bytes).methods()) {
            if (m.code().isEmpty()) continue;
            boolean hooked = false;
            for (CodeElement e : m.code().get()) {
                if (!(e instanceof Instruction)) continue; // line numbers and labels
                boolean center = e instanceof InvokeInstruction i && i.owner().asInternalName().equals("zombie/iso/PlayerCamera") && i.name().equalsString("center");
                if (center && (hooked || !hookedOnly)) count++;
                hooked = e instanceof InvokeInstruction i && i.owner().asInternalName().equals("impactshake/CameraHooks") && i.name().equalsString("beforeUpdate");
            }
        }
        return count;
    }

    static boolean calls(String owner, String method, String target) throws Exception {
        byte[] bytes;
        try (InputStream in = ClassLoader.getSystemResourceAsStream(owner + ".class")) { bytes = in.readAllBytes(); }
        for (MethodModel m : ClassFile.of().parse(bytes).methods()) {
            if (method != null && !m.methodName().equalsString(method)) continue;
            if (m.code().isEmpty()) continue;
            for (CodeElement e : m.code().get()) {
                if (e instanceof InvokeInstruction i && i.owner().asInternalName().equals("zombie/iso/PlayerCamera") && i.name().equalsString(target)) return true;
            }
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        // signed class still loads, from the game jar, with the methods added
        check(IsoCamera.class.getProtectionDomain().getCodeSource().getLocation().toString().endsWith("projectzomboid.jar"), "IsoCamera not from the game jar");
        check(IsoCamera.class.getMethod("setShakeOffset", int.class, float.class, float.class) != null, "setShakeOffset missing");

        J2SEPlatform platform = new J2SEPlatform();
        KahluaTable env = platform.newEnvironment();
        KahluaConverterManager converters = new KahluaConverterManager();
        KahluaNumberConverter.install(converters);
        // like LuaManager.Exposer: only the classes the game lists are exposed, IsoCamera is one of them
        LuaJavaClassExposer exposer = new LuaJavaClassExposer(converters, platform, env) {
            @Override
            public boolean shouldExpose(Class<?> clazz) {
                return clazz == IsoCamera.class;
            }
        };
        exposer.exposeLikeJavaRecursively(IsoCamera.class, env);

        String lua = String.join("\n",
            "assert(IsoCamera, 'no IsoCamera')",
            "assert(IsoCamera.getImpactShakeVersion() == 4, 'version')",
            "IsoCamera.setShakeOffset(1, 0.25, -0.5)",
            "assert(math.abs(IsoCamera.getShakeOffsetX(1) - 0.25) < 1e-6, 'x')",
            "assert(math.abs(IsoCamera.getShakeOffsetY(1) + 0.5) < 1e-6, 'y')",
            "IsoCamera.setShakeOffset(7, 1, 1)",           // out of range: ignored
            "assert(IsoCamera.getShakeOffsetX(7) == 0, 'range')",
            "IsoCamera.SetDeferedXY(0.125, 0.5)",
            "assert(IsoCamera.GetDeferedX() == 0.125, 'legacy')",
            "assert(IsoCamera.getShakeOffsetX(0) == 0, 'the plain offset is not our shake')",
            "IsoCamera.setShakeOffset(0, 0.25, 0.25)",
            "return 'ok'");
        LuaClosure closure = LuaCompiler.loadstring(lua, "AgentTest", env);
        KahluaThread thread = new KahluaThread(platform, env);
        LuaReturn result = new LuaCaller(converters).protectedCall(thread, closure);
        if (!result.isSuccess()) throw new AssertionError("Lua: " + result.getErrorString() + " " + result.getLuaStackTrace());

        // the camera takes a new shake only when the game works out its position
        check(IsoCamera.cameras[0].deferedX == 0.125f && IsoCamera.cameras[1].deferedX == 0f, "shake moved between camera updates");
        IsoCamera.cameras[1].center();
        check(IsoCamera.cameras[1].deferedX == 0.25f && IsoCamera.cameras[1].deferedY == -0.5f, "camera 1 shake not set");
        check(IsoCamera.cameras[0].deferedX == 0.125f, "camera 1's update moved camera 0");
        playerUpdate(0);
        check(IsoCamera.cameras[0].deferedX == 0.375f && IsoCamera.cameras[0].deferedY == 0.75f, "camera 0 shake not added to the plain offset");
        playerUpdate(0);
        check(IsoCamera.cameras[0].deferedX == 0.375f, "the shake piles up");
        // the plain offset can be read and set while we shake, and what is written into the camera itself is kept
        call(lua(env, "assert(IsoCamera.GetDeferedX() == 0.125, 'plain x') IsoCamera.SetDeferedXY(0.5, 0)"), thread, converters);
        check(IsoCamera.cameras[0].deferedX == 0.75f, "plain offset set while shaking");
        IsoCamera.cameras[0].deferedX += 0.25f;
        call(lua(env, "IsoCamera.setShakeOffset(0, 0, 0)"), thread, converters);
        playerUpdate(0);
        check(IsoCamera.cameras[0].deferedX == 0.75f && IsoCamera.cameras[0].deferedY == 0f, "other mods' offset lost after the shake");
        // the game makes new cameras (IsoCamera.init): an old shake must not be taken out of a new one
        call(lua(env, "IsoCamera.setShakeOffset(0, 0.5, 0.5)"), thread, converters);
        playerUpdate(0);
        IsoCamera.cameras[0] = new PlayerCamera(0);
        call(lua(env, "IsoCamera.setShakeOffset(0, 0, 0)"), thread, converters);
        playerUpdate(0);
        check(IsoCamera.cameras[0].deferedX == 0f && IsoCamera.cameras[0].deferedY == 0f, "old shake left in a new camera");
        checkGameCallsUpdate();
        checkPositionMoves();
        checkOtherCameraMod();
        checkDirectCalls();
        System.out.println("AgentTest OK: IsoCamera patched in place, Lua moves the camera offset");

        // 2. the mod's own Lua against the patched camera, with a fake player (test/ShakeSim.lua)
        if (args.length > 0) {
            Path root = Path.of(args[0]);
            Path modLua = root.resolve("mod/42/media/lua/client/ImpactShake");
            Object out = null;
            for (Path file : new Path[] {root.resolve("java/test/ShakeStubs.lua"), modLua.resolve("Options.lua"), modLua.resolve("Shake.lua"), root.resolve("java/test/ShakeSim.lua")}) {
                LuaClosure chunk = LuaCompiler.loadstring(Files.readString(file), file.getFileName().toString(), env);
                LuaReturn r = new LuaCaller(converters).protectedCall(thread, chunk);
                if (!r.isSuccess()) throw new AssertionError(file.getFileName() + ": " + r.getErrorString() + "\n" + r.getLuaStackTrace());
                out = r.isEmpty() ? null : r.getFirst();
            }
            System.out.println("ShakeSim OK: " + out);
        }
    }
}
