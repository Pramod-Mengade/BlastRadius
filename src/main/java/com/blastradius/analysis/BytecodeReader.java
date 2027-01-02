package com.blastradius.analysis;

import com.blastradius.analysis.CallGraph.Call;
import com.blastradius.analysis.CallGraph.Method;
import org.objectweb.asm.*;

import java.util.Arrays;

final class BytecodeReader extends ClassVisitor {
    final GraphBuilder graph = new GraphBuilder();
    private String owner;

    BytecodeReader() {
        super(Opcodes.ASM9);
    }

    void read(byte[] bytes) {
        new ClassReader(bytes).accept(this, ClassReader.SKIP_FRAMES);
    }

    @Override
    public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) {
        owner = normalize(name);
        if ((access & Opcodes.ACC_MODULE) == 0) graph.classes.add(owner);
    }

    private static String normalize(String name) {
        return name.replace('/', '.').replace('$', '.');
    }

    private static Method method(String owner, String name, String descriptor) {
        return new Method(normalize(owner), name, Arrays.stream(Type.getArgumentTypes(descriptor))
                .map(Type::getClassName).map(BytecodeReader::normalize).toList());
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                     String[] exceptions) {
        var caller = method(owner, name, descriptor);
        int flags = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
        graph.declare(caller, (access & flags) == flags && descriptor.endsWith(")V"));
        return new MethodVisitor(Opcodes.ASM9) {
            private int line = -1;

            @Override
            public void visitLineNumber(int number, Label start) {
                line = number;
            }

            @Override
            public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                graph.annotation(caller, Type.getType(desc).getClassName());
                return null;
            }

            @Override
            public void visitMethodInsn(int opcode, String target, String name, String desc, boolean itf) {
                graph.calls.add(new Call(caller, method(target, name, desc), line));
            }

            @Override
            public void visitInvokeDynamicInsn(String name, String desc, Handle bootstrap, Object... args) {
                graph.diagnostics.add("Unresolved invokedynamic in " + caller + " line " + line);
            }
        };
    }
}
