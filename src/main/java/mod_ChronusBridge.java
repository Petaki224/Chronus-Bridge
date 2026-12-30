import chronus.bridge.BridgeLoader;
import chronus.bridge.ModLoaderHandler;
import chronus.bridge.Version;

/** Entry point on Forge 1.2.5 servers (ModLoader): the jar in mods/. */
public final class mod_ChronusBridge extends BaseMod {

    public mod_ChronusBridge() {
        BridgeLoader.load("ModLoader mod");
    }

    @Override
    public String getVersion() {
        return Version.VERSION;
    }

    /** FML 1.3+ calls this too: there it takes out a connection handler FML 1.3.2 breaks (see ModLoaderHandler). */
    @Override
    public void load() {
        ModLoaderHandler.dropBroken(this);
    }
}
