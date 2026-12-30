package chronus.bridge;

/**
 * The bridge's version. Maven fills it in from pom.xml at build time (templating-maven-plugin),
 * like the version in plugin.yml and mcmod.info: pom.xml is the only place to change it.
 */
public final class Version {

    /** A compile-time constant, so FML's {@code @Mod(version = ...)} can use it. */
    public static final String VERSION = "${project.version}";

    private Version() {
    }
}
