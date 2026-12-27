package chronus.bridge.core;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.lang.instrument.ClassFileTransformer;
import java.nio.charset.StandardCharsets;
import java.security.ProtectionDomain;
import java.util.HashSet;
import java.util.Set;

/**
 * Changes two things in the server code. The classes are found by the shape of their methods,
 * not by name, so this works for every version from 1.2.5 to 1.6.4 and any obfuscation:
 *
 * <ol>
 *   <li><b>The packet class</b>: the class with a static method that returns itself and reads
 *       from a {@code DataInput(Stream)} with a boolean among its parameters (the packet reader,
 *       e.g. {@code Packet.a(DataInputStream, boolean)} in 1.2.5 or
 *       {@code Packet.a(IConsoleLogManager, DataInput, boolean, Socket)} in 1.6.4), and a static
 *       {@code void (itself, DataOutput(Stream))} (the packet writer). Both get a prologue:
 *       {@code if (Bridge.active()) return Bridge.read(...)}; the bridge then calls the method
 *       again, which runs its own code because {@link Bridge#active()} is false inside.</li>
 *   <li><b>The network manager</b>: the class that calls both the reader and the writer of the
 *       packet class (NBT code has a method of the writer's shape too, but none of the reader's).
 *       Right before each call, {@code Bridge.enter(this)} tells the bridge which connection
 *       the call is for.</li>
 * </ol>
 *
 * Only method bodies change (no methods or fields are added), so this works on classes that
 * are already loaded: the bridge usually starts after the server has loaded them.
 */
final class PacketTransformer implements ClassFileTransformer {

    private static final String BRIDGE = "chronus/bridge/core/Bridge";
    private static final String DATA_INPUT = "Ljava/io/DataInput;";
    private static final String DATA_INPUT_STREAM = "Ljava/io/DataInputStream;";
    private static final String DATA_OUTPUT = "Ljava/io/DataOutput;";
    private static final String DATA_OUTPUT_STREAM = "Ljava/io/DataOutputStream;";

    /** Cheap filter: a class that never names the java.io data streams cannot be involved. */
    private static final byte[] MARKER = "java/io/Data".getBytes(StandardCharsets.US_ASCII);

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> redefined,
                            ProtectionDomain domain, byte[] bytes) {
        if (className == null || skip(className) || !contains(bytes, MARKER)) {
            return null;
        }
        try {
            ClassReader reader = new ClassReader(bytes);
            Scan scan = scan(reader);
            boolean packetClass = scan.readName != null && scan.writeName != null;
            if (!packetClass && !scan.callsBoth()) {
                return null;
            }
            if (!Visibility.ensure(loader)) {
                // E.g. a mod that ships its own copy of such a class in a loader of its own.
                Bridge.log("skipped " + className.replace('/', '.') + ": its class loader ("
                        + (loader == null ? "bootstrap" : loader.getClass().getName()) + ") cannot reach the bridge");
                return null;
            }
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            Patch patch = new Patch(writer, className, packetClass ? scan : null, scan);
            reader.accept(patch, ClassReader.EXPAND_FRAMES);
            byte[] patched = writer.toByteArray();
            if (packetClass) {
                Bridge.log("packet class: " + className.replace('/', '.') + loaderNote(loader)
                        + " (read " + scan.readName + scan.readDesc + ", write " + scan.writeName + scan.writeDesc + ")");
            }
            if (patch.patchedCalls) {
                Bridge.log("network manager: " + className.replace('/', '.') + loaderNote(loader));
            }
            return patched;
        } catch (Throwable t) {
            Bridge.log("ERROR: could not patch " + className.replace('/', '.') + ": " + t);
            return null;
        }
    }

    /** Names the class loader when it is not the system one (FML loads the server classes itself). */
    private static String loaderNote(ClassLoader loader) {
        return loader == null || loader == ClassLoader.getSystemClassLoader() ? "" : " in " + loader.getClass().getSimpleName();
    }

    /** Classes that are never the server's network code: the JDK and the bridge's own. */
    static boolean skip(String className) {
        return className.startsWith("java/") || className.startsWith("javax/") || className.startsWith("sun/")
                || className.startsWith("jdk/") || className.startsWith("com/sun/") || className.startsWith("chronus/bridge/");
    }

    /** Whether this class is the packet class or the network manager (for classes already loaded). */
    static boolean isTarget(byte[] bytes) {
        if (!contains(bytes, MARKER)) {
            return false;
        }
        Scan scan = scan(new ClassReader(bytes));
        return (scan.readName != null && scan.writeName != null) || scan.callsBoth();
    }

    private static Scan scan(ClassReader reader) {
        Scan scan = new Scan(reader.getClassName());
        reader.accept(scan, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return scan;
    }

    /** {@code (..., DataInput[Stream], ..., boolean, ...)} returning the owner: the packet reader. */
    static boolean isRead(String owner, String desc) {
        Type method = Type.getMethodType(desc);
        if (!method.getReturnType().equals(Type.getObjectType(owner))) {
            return false;
        }
        boolean input = false;
        boolean flag = false;
        for (Type arg : method.getArgumentTypes()) {
            String d = arg.getDescriptor();
            input |= d.equals(DATA_INPUT) || d.equals(DATA_INPUT_STREAM);
            flag |= arg.getSort() == Type.BOOLEAN;
        }
        return input && flag;
    }

    /** {@code (owner, DataOutput[Stream])void}: the packet writer. */
    static boolean isWrite(String owner, String desc) {
        Type method = Type.getMethodType(desc);
        Type[] args = method.getArgumentTypes();
        return method.getReturnType().equals(Type.VOID_TYPE) && args.length == 2
                && args[0].equals(Type.getObjectType(owner))
                && (args[1].getDescriptor().equals(DATA_OUTPUT) || args[1].getDescriptor().equals(DATA_OUTPUT_STREAM));
    }

    /** First pass: does this class own the packet reader and writer, and whose does it call? */
    private static final class Scan extends ClassVisitor {
        final String owner;
        String readName;
        String readDesc;
        String writeName;
        String writeDesc;
        private final Set<String> readCalls = new HashSet<String>();
        private final Set<String> writeCalls = new HashSet<String>();

        Scan(String owner) {
            super(Opcodes.ASM9);
            this.owner = owner;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            if ((access & Opcodes.ACC_STATIC) != 0) {
                if (readName == null && isRead(owner, desc)) {
                    readName = name;
                    readDesc = desc;
                } else if (writeName == null && isWrite(owner, desc)) {
                    writeName = name;
                    writeDesc = desc;
                }
                return null; // the reader/writer are called from instance methods of the network manager
            }
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public void visitMethodInsn(int opcode, String callOwner, String callName, String callDesc, boolean itf) {
                    if (opcode == Opcodes.INVOKESTATIC && isRead(callOwner, callDesc)) {
                        readCalls.add(callOwner);
                    } else if (opcode == Opcodes.INVOKESTATIC && isWrite(callOwner, callDesc)) {
                        writeCalls.add(callOwner);
                    }
                }
            };
        }

        /** Whether this class calls both the reader and the writer of {@code packetClass}. */
        boolean callsBoth(String packetClass) {
            return readCalls.contains(packetClass) && writeCalls.contains(packetClass);
        }

        /** Whether this class calls both the reader and the writer of some class. */
        boolean callsBoth() {
            for (String owner : readCalls) {
                if (writeCalls.contains(owner)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Second pass: the prologues in the reader/writer, and Bridge.enter(this) before calls to them. */
    private static final class Patch extends ClassVisitor {
        private final String owner;
        private final Scan packet;
        private final Scan scan;
        private int version;
        boolean patchedCalls;

        Patch(ClassVisitor next, String owner, Scan packet, Scan scan) {
            super(Opcodes.ASM9, next);
            this.owner = owner;
            this.packet = packet;
            this.scan = scan;
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
            this.version = version & 0xFFFF;
            super.visit(version, access, name, signature, superName, interfaces);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
            if (packet != null && name.equals(packet.readName) && desc.equals(packet.readDesc)) {
                return new Prologue(mv, desc, "read");
            }
            if (packet != null && name.equals(packet.writeName) && desc.equals(packet.writeDesc)) {
                return new Prologue(mv, desc, "write");
            }
            if ((access & Opcodes.ACC_STATIC) != 0) {
                return mv;
            }
            return new MethodVisitor(Opcodes.ASM9, mv) {
                @Override
                public void visitMethodInsn(int opcode, String callOwner, String callName, String callDesc, boolean itf) {
                    if (opcode == Opcodes.INVOKESTATIC && scan.callsBoth(callOwner)
                            && (isRead(callOwner, callDesc) || isWrite(callOwner, callDesc))) {
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "enter", "(Ljava/lang/Object;)V", false);
                        patchedCalls = true;
                    }
                    super.visitMethodInsn(opcode, callOwner, callName, callDesc, itf);
                }
            };
        }

        /**
         * {@code if (Bridge.active()) return Bridge.read(Owner.class, new Object[] {args});}
         * (or {@code Bridge.write(...); return;}) in front of the method's own code.
         */
        private final class Prologue extends MethodVisitor {
            private final String desc;
            private final String kind;

            Prologue(MethodVisitor mv, String desc, String kind) {
                super(Opcodes.ASM9, mv);
                this.desc = desc;
                this.kind = kind;
            }

            @Override
            public void visitCode() {
                super.visitCode();
                Label own = new Label();
                super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "active", "()Z", false);
                super.visitJumpInsn(Opcodes.IFEQ, own);
                Type[] args = Type.getArgumentTypes(desc);
                super.visitLdcInsn(Type.getObjectType(owner));
                super.visitIntInsn(Opcodes.SIPUSH, args.length);
                super.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
                int slot = 0;
                for (int i = 0; i < args.length; i++) {
                    super.visitInsn(Opcodes.DUP);
                    super.visitIntInsn(Opcodes.SIPUSH, i);
                    super.visitVarInsn(args[i].getOpcode(Opcodes.ILOAD), slot);
                    box(args[i]);
                    super.visitInsn(Opcodes.AASTORE);
                    slot += args[i].getSize();
                }
                if (kind.equals("read")) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "read",
                            "(Ljava/lang/Class;[Ljava/lang/Object;)Ljava/lang/Object;", false);
                    super.visitTypeInsn(Opcodes.CHECKCAST, Type.getReturnType(desc).getInternalName());
                    super.visitInsn(Opcodes.ARETURN);
                } else {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "write",
                            "(Ljava/lang/Class;[Ljava/lang/Object;)V", false);
                    super.visitInsn(Opcodes.RETURN);
                }
                super.visitLabel(own);
                if (version >= Opcodes.V1_6) {
                    // The jump target needs a stack map frame: the method's arguments, empty stack.
                    Object[] locals = new Object[args.length];
                    for (int i = 0; i < args.length; i++) {
                        locals[i] = frameType(args[i]);
                    }
                    super.visitFrame(Opcodes.F_NEW, locals.length, locals, 0, new Object[0]);
                }
            }

            private void box(Type type) {
                // Java 8 source (the bridge runs on the servers' Java 8): no switch expressions.
                switch (type.getSort()) {
                    case Type.BOOLEAN:
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;", false);
                        break;
                    case Type.INT:
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false);
                        break;
                    case Type.OBJECT:
                    case Type.ARRAY:
                        break;
                    default:
                        throw new IllegalStateException("unexpected parameter type " + type);
                }
            }
        }
    }

    /** A method argument as a stack map frame entry. */
    private static Object frameType(Type type) {
        switch (type.getSort()) {
            case Type.BOOLEAN:
            case Type.BYTE:
            case Type.CHAR:
            case Type.SHORT:
            case Type.INT:
                return Opcodes.INTEGER;
            case Type.FLOAT:
                return Opcodes.FLOAT;
            case Type.LONG:
                return Opcodes.LONG;
            case Type.DOUBLE:
                return Opcodes.DOUBLE;
            default:
                return type.getInternalName();
        }
    }

    static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
