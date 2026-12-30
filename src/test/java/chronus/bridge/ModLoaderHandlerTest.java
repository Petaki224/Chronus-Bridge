package chronus.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import cpw.mods.fml.common.modloader.ModLoaderConnectionHandler;
import org.junit.jupiter.api.Test;

/** How ChronusBridge takes its own ModLoader connection handler out of FML 1.3.2's registry. */
class ModLoaderHandlerTest {

    /** Like FML's NetworkRegistry: the handlers in a Set, next to other collections. */
    static class Registry {
        final Set<Object> connectionHandlers = new LinkedHashSet<Object>();
        final List<String> channels = new ArrayList<String>();
        Set<Object> notThere;
    }

    @Test
    void takesOutOnlyTheHandlerOfItsOwnMod() throws Exception {
        Object mine = new Object();
        Registry registry = new Registry();
        Object other = new ModLoaderConnectionHandler(new Object());
        Object notModLoader = new Object();
        registry.connectionHandlers.add(other);
        registry.connectionHandlers.add(new ModLoaderConnectionHandler(mine));
        registry.connectionHandlers.add(notModLoader);
        registry.channels.add("Chronus");

        assertEquals(1, ModLoaderHandler.drop(registry, mine));

        Iterator<Object> left = registry.connectionHandlers.iterator();
        assertSame(other, left.next());
        assertSame(notModLoader, left.next());
        assertFalse(left.hasNext());
        assertEquals(1, registry.channels.size());
        assertEquals(0, ModLoaderHandler.drop(registry, mine));
    }

    @Test
    void withoutFmlNothingHappens() {
        ModLoaderHandler.dropBroken(new Object()); // no NetworkRegistry on the class path: returns quietly
    }
}
