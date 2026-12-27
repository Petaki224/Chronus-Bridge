package chronus.bridge;

import org.bukkit.plugin.java.JavaPlugin;

/** Entry point on Bukkit servers (CraftBukkit, MCPC, Cauldron): the jar in plugins/. */
public final class BukkitPlugin extends JavaPlugin {

    public BukkitPlugin() {
        BridgeLoader.load("Bukkit plugin");
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
