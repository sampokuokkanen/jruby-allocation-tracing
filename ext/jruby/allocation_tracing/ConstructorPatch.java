package allocation_tracing.jruby;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.jruby.org.objectweb.asm.ClassReader;
import org.jruby.org.objectweb.asm.ClassVisitor;
import org.jruby.org.objectweb.asm.ClassWriter;
import org.jruby.org.objectweb.asm.MethodVisitor;
import org.jruby.org.objectweb.asm.Opcodes;

/** Adds Hook.allocated(runtime, this) to the end of each constructor that takes a runtime. */
final class ConstructorPatch implements ClassFileTransformer {
    private final Class<?> target;

    ConstructorPatch(Class<?> target) { this.target = target; }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
        if (type != target) return null;

        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] throwing) {
                MethodVisitor method = super.visitMethod(access, name, desc, signature, throwing);
                if (!name.equals("<init>") || !desc.startsWith("(Lorg/jruby/Ruby;")) return method;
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
