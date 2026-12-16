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
import zombie.iso.IsoCamera;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Run by build.ps1 with the agent: java -javaagent:build/impactshake-agent.jar -cp projectzomboid.jar AgentTest.java
 * Checks that IsoCamera got the methods and that Lua (the game's Kahlua, the game's number converter)
 * can call them and moves the camera offset.
 */
public class AgentTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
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
            "assert(IsoCamera.getImpactShakeVersion() == 1, 'version')",
            "IsoCamera.setShakeOffset(1, 0.25, -0.5)",
            "assert(math.abs(IsoCamera.getShakeOffsetX(1) - 0.25) < 1e-6, 'x')",
            "assert(math.abs(IsoCamera.getShakeOffsetY(1) + 0.5) < 1e-6, 'y')",
            "IsoCamera.setShakeOffset(7, 1, 1)",           // out of range: ignored
            "assert(IsoCamera.getShakeOffsetX(7) == 0, 'range')",
            "IsoCamera.SetDeferedXY(0.125, 0.5)",
            "assert(IsoCamera.GetDeferedX() == 0.125, 'legacy')",
            "return 'ok'");
        LuaClosure closure = LuaCompiler.loadstring(lua, "AgentTest", env);
        KahluaThread thread = new KahluaThread(platform, env);
        LuaReturn result = new LuaCaller(converters).protectedCall(thread, closure);
        if (!result.isSuccess()) throw new AssertionError("Lua: " + result.getErrorString() + " " + result.getLuaStackTrace());

        check(IsoCamera.cameras[1].deferedX == 0.25f && IsoCamera.cameras[1].deferedY == -0.5f, "camera 1 offset not set");
        check(IsoCamera.cameras[0].deferedX == 0.125f, "camera 0 offset not set");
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
