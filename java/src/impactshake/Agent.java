package impactshake;

import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.AccessFlag;
import java.security.ProtectionDomain;
import java.util.Set;

/**
 * Java agent (-javaagent:impactshake/impactshake-agent.jar in ProjectZomboid64.json).
 *
 * Since 42.23 projectzomboid.jar is signed, so a replaced zombie/iso/IsoCamera.class in the game folder
 * no longer loads (SecurityException: signer information does not match). Instead this agent adds a few
 * public static methods to IsoCamera while the game loads it. Each one only calls the method of the same
 * name in {@link CameraHooks}. PlayerCamera.update() and center(), where the game works out the camera
 * position, each get one call at their start: the first takes our old shake out of the offset, the second
 * puts the new one in. The few classes that call center() themselves, without update(), take the old shake
 * out right before that call. No game file is modified.
 *
 * If IsoCamera cannot be patched the game runs normally, only without shake. If only PlayerCamera cannot,
 * the shake still works, see CameraHooks.setShakeOffset.
 */
public final class Agent {
    private static final String ISO_CAMERA = "zombie/iso/IsoCamera";
    private static final String PLAYER_CAMERA = "zombie/iso/PlayerCamera";
    private static final ClassDesc PLAYER_CAMERA_DESC = ClassDesc.of("zombie.iso.PlayerCamera");
    /**
     * The classes that call PlayerCamera.center() directly: the zoom buffer (every frame, from Core.StartFrame),
     * the save thumbnail, and pzopt's smooth vehicles (most frames in a car). AgentTest checks the game's list.
     */
    private static final Set<String> CENTER_CALLERS = Set.of(
        "zombie/core/textures/MultiTextureFBO2", "zombie/savefile/SavefileThumbnail", "pzopt/VehicleSmooth");
    // Not CameraHooks.class: the transformer must not load or link other classes while IsoCamera loads.
    private static final ClassDesc HOOKS = ClassDesc.of("impactshake.CameraHooks");

    /** The forwarders: name and signature of each public static method in CameraHooks. */
    private static final Object[][] METHODS = {
        {"getImpactShakeVersion", MethodTypeDesc.of(ConstantDescs.CD_int)},
        {"getShakeOffsetX", MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_int)},
        {"getShakeOffsetY", MethodTypeDesc.of(ConstantDescs.CD_float, ConstantDescs.CD_int)},
        {"setShakeOffset", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_int, ConstantDescs.CD_float, ConstantDescs.CD_float)},
        {"GetDeferedX", MethodTypeDesc.of(ConstantDescs.CD_float)},
        {"GetDeferedY", MethodTypeDesc.of(ConstantDescs.CD_float)},
        {"SetDeferedXY", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_float, ConstantDescs.CD_float)},
    };

    /** Same as CameraHooks.VERSION (not read from there, see HOOKS). */
    private static final int VERSION = 4;

    /** True once PlayerCamera.update() and center() call CameraHooks. */
    static volatile boolean cameraHooked;

    private Agent() {
    }

    public static void premain(String args, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(Module module, ClassLoader loader, String className, Class<?> redefined,
                    ProtectionDomain domain, byte[] bytes) {
                if (redefined != null) {
                    return null;
                }
                if (ISO_CAMERA.equals(className)) {
                    try {
                        byte[] patched = patchIsoCamera(bytes);
                        System.out.println("ImpactShake agent: IsoCamera patched (version " + VERSION + ")");
                        return patched;
                    } catch (Throwable t) {
                        System.err.println("ImpactShake agent: could not patch IsoCamera, camera shake is off: " + t);
                    }
                } else if (PLAYER_CAMERA.equals(className)) {
                    try {
                        byte[] patched = patchPlayerCamera(bytes);
                        cameraHooked = true;
                        System.out.println("ImpactShake agent: PlayerCamera patched");
                        return patched;
                    } catch (Throwable t) {
                        System.err.println("ImpactShake agent: could not patch PlayerCamera, the shake is set directly: " + t);
                    }
                } else if (className != null && CENTER_CALLERS.contains(className)) {
                    try {
                        byte[] patched = patchCenterCalls(bytes);
                        System.out.println("ImpactShake agent: " + className + " patched");
                        return patched;
                    } catch (Throwable t) {
                        System.err.println("ImpactShake agent: could not patch " + className
                            + ", the camera may drift next to other mods that move it: " + t);
                    }
                }
                return null;
            }
        });
    }

    /** IsoCamera with the METHODS added, each forwarding to the same method in CameraHooks. */
    static byte[] patchIsoCamera(byte[] bytes) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(bytes);
        return classFile.transformClass(model, ClassTransform.endHandler(builder -> {
            for (Object[] method : METHODS) {
                String name = (String) method[0];
                if (hasMethod(model, name)) {
                    continue; // the game or another agent has one by this name: never add a duplicate
                }
                addForwarder(builder, name, (MethodTypeDesc) method[1]);
            }
        }));
    }

    /** PlayerCamera with a call to CameraHooks at the start of update() and of center(). */
    static byte[] patchPlayerCamera(byte[] bytes) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(bytes);
        for (String name : new String[] {"update", "center"}) {
            if (model.methods().stream().noneMatch(method -> isPlain(method, name))) {
                throw new IllegalStateException("PlayerCamera." + name + "() not found");
            }
        }
        byte[] patched = classFile.transformClass(model, (builder, element) -> {
            if (element instanceof MethodModel method && isPlain(method, "update")) {
                builder.transformMethod(method, MethodTransform.transformingCode(callAtStart("beforeUpdate")));
            } else if (element instanceof MethodModel method && isPlain(method, "center")) {
                builder.transformMethod(method, MethodTransform.transformingCode(callAtStart("beforeCenter")));
            } else {
                builder.with(element);
            }
        });
        ClassModel result = classFile.parse(patched);
        if (!startsWithHook(result, "update", "beforeUpdate") || !startsWithHook(result, "center", "beforeCenter")) {
            throw new IllegalStateException("the calls were not added");
        }
        return patched;
    }

    /**
     * The class with CameraHooks.beforeUpdate(camera) before each of its calls to camera.center(). It cannot be
     * done inside center(): another mod's hook there may run before ours and would see our old shake.
     */
    static byte[] patchCenterCalls(byte[] bytes) {
        ClassFile classFile = ClassFile.of();
        int[] calls = {0};
        byte[] patched = classFile.transformClass(classFile.parse(bytes), ClassTransform.transformingMethodBodies((code, element) -> {
            if (element instanceof InvokeInstruction call && call.owner().asSymbol().equals(PLAYER_CAMERA_DESC)
                    && call.name().equalsString("center") && call.typeSymbol().equals(MethodTypeDesc.of(ConstantDescs.CD_void))) {
                code.dup();
                code.invokestatic(HOOKS, "beforeUpdate", MethodTypeDesc.of(ConstantDescs.CD_void, PLAYER_CAMERA_DESC));
                calls[0]++;
            }
            code.with(element);
        }));
        if (calls[0] == 0) {
            throw new IllegalStateException("no call to PlayerCamera.center() found");
        }
        return patched;
    }

    /** Puts CameraHooks.hook(this) at the start of a method. */
    private static CodeTransform callAtStart(String hook) {
        return new CodeTransform() {
            @Override
            public void atStart(CodeBuilder code) {
                code.aload(0);
                code.invokestatic(HOOKS, hook, MethodTypeDesc.of(ConstantDescs.CD_void, PLAYER_CAMERA_DESC));
            }

            @Override
            public void accept(CodeBuilder code, CodeElement element) {
                code.with(element);
            }
        };
    }

    /** Whether the first call in the method is CameraHooks.hook. */
    private static boolean startsWithHook(ClassModel model, String name, String hook) {
        for (MethodModel method : model.methods()) {
            if (isPlain(method, name)) {
                for (CodeElement element : method.code().orElseThrow()) {
                    if (element instanceof InvokeInstruction call) {
                        return call.owner().asSymbol().equals(HOOKS) && call.name().equalsString(hook);
                    }
                }
            }
        }
        return false;
    }

    /** An instance method of this name without arguments or result. */
    private static boolean isPlain(MethodModel method, String name) {
        return method.methodName().equalsString(name)
            && method.methodTypeSymbol().equals(MethodTypeDesc.of(ConstantDescs.CD_void))
            && !method.flags().has(AccessFlag.STATIC);
    }

    private static boolean hasMethod(ClassModel model, String name) {
        for (MethodModel method : model.methods()) {
            if (method.methodName().equalsString(name)) {
                return true;
            }
        }
        return false;
    }

    private static void addForwarder(ClassBuilder builder, String name, MethodTypeDesc type) {
        builder.withMethodBody(name, type, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> {
            int slot = 0;
            for (ClassDesc param : type.parameterList()) {
                TypeKind kind = TypeKind.from(param);
                code.loadLocal(kind, slot);
                slot += kind.slotSize();
            }
            code.invokestatic(HOOKS, name, type);
            code.return_(TypeKind.from(type.returnType()));
        });
    }
}
