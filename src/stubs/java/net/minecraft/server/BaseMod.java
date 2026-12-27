package net.minecraft.server;

/** Compile-time stand-in for ModLoader's BaseMod as MCPC relocates it. */
public abstract class BaseMod {
    public abstract String getVersion();

    public abstract void load();
}
