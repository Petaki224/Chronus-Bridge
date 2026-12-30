package chronus.bridge;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Iterator;

/**
 * FML 1.3+ also loads ChronusBridge's ModLoader class ({@code mod_ChronusBridge}, for Forge 1.2.5),
 * and gives every ModLoader mod a connection handler. On an FML 1.3.2 server that handler fails
 * at every disconnect ({@code ModLoaderHelper.sidedHelper} is null on a server there): the server
 * logs a SEVERE error, and the connection handlers after it in the list, other mods' too, never
 * hear of the disconnect. ChronusBridge needs no such handler, so it takes its own out again, in
 * {@code load()}: FML registers the handler just before. Where FML sets {@code sidedHelper} on
 * the server (FML 1.4 and later), nothing is changed.
 */
public final class ModLoaderHandler {

    static final String HANDLER = "cpw.mods.fml.common.modloader.ModLoaderConnectionHandler";

    private ModLoaderHandler() {
    }

    /** Called from the ModLoader mod's {@code load()}, with the mod itself. */
    public static void dropBroken(Object mod) {
        try {
            ClassLoader loader = mod.getClass().getClassLoader();
            Class<?> helper;
            Class<?> registry;
            try {
                helper = Class.forName("cpw.mods.fml.common.modloader.ModLoaderHelper", true, loader);
                registry = Class.forName("cpw.mods.fml.common.network.NetworkRegistry", true, loader);
            } catch (ClassNotFoundException e) {
                return; // not FML 1.3+ (Forge 1.2.5 has its own ModLoader)
            }
            if (helper.getField("sidedHelper").get(null) != null) {
                return;
            }
            drop(registry.getMethod("instance").invoke(null), mod);
        } catch (Throwable t) {
            System.out.println("[ChronusBridge] Could not take out FML's connection handler for mod_ChronusBridge"
                    + " (FML 1.3.2 then logs an error at every disconnect): " + t);
        }
    }

    /**
     * Takes out of the collections in {@code registry} (FML's NetworkRegistry) every ModLoader
     * connection handler of {@code mod}. Returns how many.
     */
    static int drop(Object registry, Object mod) throws Exception {
        int dropped = 0;
        for (Class<?> c = registry.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !Collection.class.isAssignableFrom(f.getType())) {
                    continue;
                }
                f.setAccessible(true);
                Collection<?> handlers = (Collection<?>) f.get(registry);
                if (handlers == null) {
                    continue;
                }
                for (Iterator<?> it = handlers.iterator(); it.hasNext(); ) {
                    Object h = it.next();
                    if (h != null && h.getClass().getName().equals(HANDLER) && modOf(h) == mod) {
                        it.remove();
                        dropped++;
                    }
                }
            }
        }
        return dropped;
    }

    private static Object modOf(Object handler) throws Exception {
        Field mod = handler.getClass().getDeclaredField("mod");
        mod.setAccessible(true);
        return mod.get(handler);
    }
}
