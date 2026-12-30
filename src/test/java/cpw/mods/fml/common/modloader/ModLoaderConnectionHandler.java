package cpw.mods.fml.common.modloader;

/** Stands in for FML's class of that name in the tests: a ModLoader mod's connection handler. */
public class ModLoaderConnectionHandler {

    private final Object mod;

    public ModLoaderConnectionHandler(Object mod) {
        this.mod = mod;
    }
}
