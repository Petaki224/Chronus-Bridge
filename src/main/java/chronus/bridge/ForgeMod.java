package chronus.bridge;

import cpw.mods.fml.common.Mod;

/**
 * Entry point on Forge servers 1.3-1.6 (FML): the jar in mods/. Server-side only: without
 * {@code @NetworkMod} FML does not ask clients to have it.
 */
@Mod(modid = "ChronusBridge", name = "Chronus Bridge", version = Version.VERSION)
public final class ForgeMod {

    public ForgeMod() {
        BridgeLoader.load("Forge mod");
    }
}
