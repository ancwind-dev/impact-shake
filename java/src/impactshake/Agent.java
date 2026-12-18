package impactshake;

import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.AccessFlag;
import java.security.ProtectionDomain;

/**
 * Java agent (-javaagent:impactshake/impactshake-agent.jar in ProjectZomboid64.json).
 *
 * Since 42.23 projectzomboid.jar is signed, so a replaced zombie/iso/IsoCamera.class in the game folder
 * no longer loads (SecurityException: signer information does not match). Instead this agent adds a few
 * public static methods to IsoCamera while the game loads it. Each one only calls the method of the same
 * name in {@link CameraHooks}. PlayerCamera.center(), where the game works out the camera position on
 * every camera update, gets one call at its start that hands it the new offset. No game file is modified.
 *
 * If IsoCamera cannot be patched the game runs normally, only without shake. If only PlayerCamera cannot,
 * the shake still works, see CameraHooks.setShakeOffset.
 */
public final class Agent {
    private static final String ISO_CAMERA = "zombie/iso/IsoCamera";
    private static final String PLAYER_CAMERA = "zombie/iso/PlayerCamera";
    private static final ClassDesc PLAYER_CAMERA_DESC = ClassDesc.of("zombie.iso.PlayerCamera");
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
    private static final int VERSION = 3;

    /** True once PlayerCamera.center() calls CameraHooks.beforeCenter. */
    static volatile boolean centerHooked;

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
                        centerHooked = true;
                        System.out.println("ImpactShake agent: PlayerCamera patched");
                        return patched;
                    } catch (Throwable t) {
                        System.err.println("ImpactShake agent: could not patch PlayerCamera, offsets are set directly: " + t);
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

    /** PlayerCamera with CameraHooks.beforeCenter(this) at the start of center(). */
    static byte[] patchPlayerCamera(byte[] bytes) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(bytes);
        if (model.methods().stream().noneMatch(Agent::isCenter)) {
            throw new IllegalStateException("PlayerCamera.center() not found");
        }
        return classFile.transformClass(model, ClassTransform.transformingMethodBodies(Agent::isCenter, new CodeTransform() {
            @Override
            public void atStart(CodeBuilder code) {
                code.aload(0);
                code.invokestatic(HOOKS, "beforeCenter", MethodTypeDesc.of(ConstantDescs.CD_void, PLAYER_CAMERA_DESC));
            }

            @Override
            public void accept(CodeBuilder code, CodeElement element) {
                code.with(element);
            }
        }));
    }

    private static boolean isCenter(MethodModel method) {
        return method.methodName().equalsString("center")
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
