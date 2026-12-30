package chronus.bridge.core;

import org.objectweb.asm.Type;

import java.io.DataInput;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * The server's own packet reader and writer, called by reflection. While the bridge calls them,
 * {@link #running()} is true, so their prologue (see {@link PacketTransformer}) lets their own
 * code run instead of handing the call back to the bridge.
 */
final class OriginalCode {

    /** Set while the bridge itself calls the reader or writer. */
    private static final ThreadLocal<Boolean> RUNNING = new ThreadLocal<Boolean>();

    /** One entry per packet class: in practice one, the server's, which is never unloaded. */
    private static final Map<Class<?>, OriginalCode> CACHE = Collections.synchronizedMap(new HashMap<Class<?>, OriginalCode>());

    private final Method read;
    private final Method write;
    /** Which of the reader's arguments is the input stream (-1: none). */
    final int inputArg;

    private OriginalCode(Class<?> packetClass) {
        String owner = Type.getInternalName(packetClass);
        Method r = null;
        Method w = null;
        for (Method m : packetClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())) {
                continue;
            }
            String desc = Type.getMethodDescriptor(m);
            if (r == null && PacketTransformer.isRead(owner, desc)) {
                r = m;
            } else if (w == null && PacketTransformer.isWrite(owner, desc)) {
                w = m;
            }
        }
        if (r == null || w == null) {
            throw new IllegalStateException("packet reader/writer missing in " + packetClass.getName());
        }
        r.setAccessible(true);
        w.setAccessible(true);
        int input = -1;
        Class<?>[] params = r.getParameterTypes();
        for (int i = 0; i < params.length; i++) {
            if (params[i] == DataInputStream.class || params[i] == DataInput.class) {
                input = i;
            }
        }
        this.read = r;
        this.write = w;
        this.inputArg = input;
    }

    static OriginalCode of(Class<?> packetClass) {
        synchronized (CACHE) {
            OriginalCode original = CACHE.get(packetClass);
            if (original == null) {
                original = new OriginalCode(packetClass);
                CACHE.put(packetClass, original);
            }
            return original;
        }
    }

    /** Whether the bridge is calling the server's own reader or writer on this thread. */
    static boolean running() {
        return RUNNING.get() != null;
    }

    Object read(Object[] args) throws IOException {
        return call(read, args);
    }

    void write(Object[] args) throws IOException {
        call(write, args);
    }

    private static Object call(Method method, Object[] args) throws IOException {
        RUNNING.set(Boolean.TRUE);
        try {
            return method.invoke(null, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IOException(cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        } finally {
            RUNNING.remove();
        }
    }
}
