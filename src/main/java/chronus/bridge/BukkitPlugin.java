package chronus.bridge;

import org.bukkit.plugin.java.JavaPlugin;

/** Entry point on Bukkit servers (CraftBukkit, MCPC, Cauldron): the jar in plugins/. */
public final class BukkitPlugin extends JavaPlugin {

    /**
     * Starts the bridge as soon as Bukkit loads the plugin, the same way the Forge and ModLoader
     * entry points do. On a /reload Bukkit creates the plugin again; BridgeLoader then sees that
     * the bridge is already running and does nothing.
     */
    public BukkitPlugin() {
        BridgeLoader.load("Bukkit plugin");
    }

    /**
     * Empty on purpose: the bridge already started in the constructor. It patches the server's
     * network code and has no commands, listeners or config, so there is nothing to enable.
     */
    @Override
    public void onEnable() {
    }

    /**
     * Empty on purpose: patched classes cannot be undone while the server runs, so the bridge
     * stays active until the server stops, also after /reload or disabling the plugin.
     */
    @Override
    public void onDisable() {
    }
}
