/** Compile-time stand-in for ModLoader's BaseMod on a plain Forge 1.2.5 server (default package). */
public abstract class BaseMod {
    public abstract String getVersion();

    public abstract void load();
}
