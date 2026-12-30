package chronus.bridge;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every place that names the version gets it from pom.xml (passed in by surefire). */
class VersionTest {

    private static final String POM = System.getProperty("project.version");

    @Test
    void versionClass() {
        assertNotNull(POM, "run through Maven: surefire passes project.version");
        assertEquals(POM, Version.VERSION);
    }

    @Test
    void pluginYml() throws IOException {
        assertTrue(resource("/plugin.yml").contains("\nversion: " + POM + "\n"), "plugin.yml");
    }

    @Test
    void mcmodInfo() throws IOException {
        assertTrue(resource("/mcmod.info").contains("\"version\": \"" + POM + "\""), "mcmod.info");
    }

    private static String resource(String name) throws IOException {
        InputStream in = VersionTest.class.getResourceAsStream(name);
        assertNotNull(in, name);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
        in.close();
        return out.toString("UTF-8").replace("\r\n", "\n");
    }
}
