package chronus.bridge;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The folder the attach jars are unpacked to. */
class BridgeLoaderTest {

    @Test
    void isNewForEveryStart() throws Exception {
        File first = BridgeLoader.privateDirectory();
        File second = BridgeLoader.privateDirectory();
        try {
            assertTrue(first.isDirectory());
            assertTrue(second.isDirectory());
            assertNotEquals(first, second);
            assertTrue(first.getName().startsWith("chronus-bridge-"));
            assertEquals(0, first.list().length, "empty");
        } finally {
            first.delete();
            second.delete();
        }
    }

    @Test
    void isOnlyForTheServersUser() throws Exception {
        File dir = BridgeLoader.privateDirectory();
        try {
            PosixFileAttributeView posix = Files.getFileAttributeView(dir.toPath(), PosixFileAttributeView.class);
            assumeTrue(posix != null, "no POSIX permissions on this system");
            assertEquals("rwx------", PosixFilePermissions.toString(posix.readAttributes().permissions()));
        } finally {
            dir.delete();
        }
    }
}
