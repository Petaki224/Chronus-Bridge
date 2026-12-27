package chronus.bridge.core;

import java.lang.reflect.Method;

/**
 * Makes sure the server's classes can call the bridge. The bridge sits on the system class
 * path; FML's LaunchClassLoader (1.6) and RelaunchClassLoader (1.3-1.5) load the server's
 * classes themselves and do not ask their parent, unless told to for a package.
 */
final class Visibility {

    private Visibility() {
    }

    static boolean ensure(ClassLoader loader) {
        if (loader == null) {
            return false;
        }
        // Exclusion first: the FML loaders remember a class they failed to find. The method is
        // public in LaunchClassLoader, private in RelaunchClassLoader.
        Method exclude = exclusionMethod(loader.getClass());
        if (exclude != null) {
            try {
                exclude.setAccessible(true);
                exclude.invoke(loader, "chronus.bridge.");
            } catch (Throwable t) {
                Bridge.log("could not open " + loader.getClass().getName() + " to the bridge: " + t);
            }
        }
        try {
            return Class.forName(Bridge.class.getName(), false, loader) == Bridge.class;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Method exclusionMethod(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod("addClassLoaderExclusion", String.class);
            } catch (NoSuchMethodException e) {
                // an ordinary class loader so far: it asks its parent first
            }
        }
        return null;
    }
}
