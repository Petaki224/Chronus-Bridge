import chronus.bridge.BridgeLoader;

/** Entry point on Forge 1.2.5 servers (ModLoader): the jar in mods/. */
public final class mod_ChronusBridge extends BaseMod {

    public mod_ChronusBridge() {
        BridgeLoader.load("ModLoader mod");
    }

    @Override
    public String getVersion() {
        return "0.1.0";
    }

    @Override
    public void load() {
    }
}
