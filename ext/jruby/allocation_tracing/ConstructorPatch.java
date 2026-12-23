package allocation_tracing.jruby;

import allocation_tracing.Hook;
import java.security.ProtectionDomain;
import org.jruby.org.objectweb.asm.ClassReader;
import org.jruby.org.objectweb.asm.ClassVisitor;
import org.jruby.org.objectweb.asm.ClassWriter;
import org.jruby.org.objectweb.asm.MethodVisitor;
import org.jruby.org.objectweb.asm.Opcodes;

/** Adds Hook.allocated(runtime, this) to the end of each constructor that takes a runtime. */
public final class ConstructorPatch implements Hook.Patcher {
    private final Class<?> target;
    private volatile int patched;
    private volatile Throwable failure;

    public ConstructorPatch(Class<?> target) { this.target = target; }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
        if (type != target) return null;

        patched = 0;
        failure = null;
        try {
            return patch(bytes);
        } catch (Throwable t) {
            failure = t;
            return null;
        }
    }

    @Override
    public void verify() {
        if (failure == null && patched > 0) return;
        throw new IllegalStateException("cannot trace allocations: no constructor of " + target.getName() +
                " was patched, this JRuby may not be supported", failure);
    }

    private byte[] patch(byte[] bytes) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] throwing) {
                MethodVisitor method = super.visitMethod(access, name, desc, signature, throwing);
                if (!name.equals("<init>") || !desc.startsWith("(Lorg/jruby/Ruby;")) return method;
                patched++;
                return new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.RETURN) {
                            visitVarInsn(Opcodes.ALOAD, 1);
                            visitVarInsn(Opcodes.ALOAD, 0);
                            visitMethodInsn(Opcodes.INVOKESTATIC, "allocation_tracing/Hook", "allocated",
                                    "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }
}
