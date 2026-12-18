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
import java.util.Set;

/**
 * Java agent (-javaagent:impactshake/impactshake-agent.jar in ProjectZomboid64.json).
 *
 * Since 42.23 projectzomboid.jar is signed, so a replaced zombie/iso/IsoCamera.class in the game folder
 * no longer loads (SecurityException: signer information does not match). Instead this agent adds a few
 * public static methods to IsoCamera while the game loads it. Each one only calls the method of the same
 * name in {@link CameraHooks}. IsoCamera.update() and updateAll() also get one call at their start,
 * which hands the new offset to the camera. Nothing else in IsoCamera changes, no game file is modified.
 *
 * If anything goes wrong the class is left as it is: the game runs normally, only without shake.
 */
public final class Agent {
    private static final String TARGET = "zombie/iso/IsoCamera";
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
    private static final int VERSION = 2;

    /** The game's camera updates (static, no arguments): each starts with CameraHooks.beforeCameraUpdate(). */
    private static final Set<String> UPDATES = Set.of("update", "updateAll");
    private static final MethodTypeDesc NO_ARGS = MethodTypeDesc.of(ConstantDescs.CD_void);

    private Agent() {
    }

    public static void premain(String args, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(Module module, ClassLoader loader, String className, Class<?> redefined,
                    ProtectionDomain domain, byte[] bytes) {
                if (!TARGET.equals(className) || redefined != null) {
                    return null;
                }
                try {
                    byte[] patched = patch(bytes);
                    System.out.println("ImpactShake agent: IsoCamera patched (version " + VERSION + ")");
                    return patched;
                } catch (Throwable t) {
                    System.err.println("ImpactShake agent: could not patch IsoCamera, camera shake is off: " + t);
                    return null;
                }
            }
        });
    }

    /** IsoCamera with the METHODS added and the hook at the start of the UPDATES. */
    static byte[] patch(byte[] bytes) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(bytes);
        if (hasMethod(model, "getImpactShakeVersion")) {
            return bytes; // already patched (agent listed twice?)
        }
        for (String name : UPDATES) {
            if (model.methods().stream().noneMatch(method -> isUpdate(method, name))) {
                throw new IllegalStateException("IsoCamera." + name + "() not found");
            }
        }
        ClassTransform hookUpdates = ClassTransform.transformingMethodBodies(
            method -> UPDATES.stream().anyMatch(name -> isUpdate(method, name)),
            new CodeTransform() {
                @Override
                public void atStart(CodeBuilder code) {
                    code.invokestatic(HOOKS, "beforeCameraUpdate", NO_ARGS);
                }

                @Override
                public void accept(CodeBuilder code, CodeElement element) {
                    code.with(element);
                }
            });
        return classFile.transformClass(model, hookUpdates.andThen(ClassTransform.endHandler(builder -> {
            for (Object[] method : METHODS) {
                String name = (String) method[0];
                if (hasMethod(model, name)) {
                    continue; // the game or another agent has one by this name: never add a duplicate
                }
                addForwarder(builder, name, (MethodTypeDesc) method[1]);
            }
        })));
    }

    private static boolean isUpdate(MethodModel method, String name) {
        return method.methodName().equalsString(name) && method.methodTypeSymbol().equals(NO_ARGS)
            && method.flags().has(AccessFlag.STATIC);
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
