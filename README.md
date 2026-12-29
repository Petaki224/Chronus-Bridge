<p align="center"><img src="Chronus.jpg" alt="Chronus" width="200"></p>

# ChronusBridge

Lets [Chronus](https://github.com/Petaki224/Chronus) switch players to and from a **modded** server, with any mods.

To switch a player, Chronus has to know where each packet ends, and the pre-netty protocol does not say (there is no length prefix). For vanilla servers Chronus knows every packet layout. Mods add packets and change layouts, and Chronus cannot know those for every mod. ChronusBridge solves that from inside the server: it marks where each packet starts and ends, whatever the mod.

## Dependencies

| | |
|---|---|
| Minecraft | 1.2.5 – 1.6.4 |
| Server types | CraftBukkit, Tekkit, MCPC+ (as a plugin); Forge, FML (as a mod) |
| Java | 6 or newer (tested on Java 8) |
| Other plugins or mods | none |
| Clients | nothing: server-side only |

## When you need it

- **Modded servers: yes.** Without it, a player on a modded server is kicked as soon as a mod sends a packet Chronus does not know, with: *"... This is a Forge server: install ChronusBridge on it (plugins/ or mods/)."*
- **Vanilla and CraftBukkit servers: no.** Plugins talk through plugin messages, which Chronus knows.

## Setup

1. Put `ChronusBridge.jar` in the server's `plugins/` folder (CraftBukkit, Tekkit, MCPC+) **or** its `mods/` folder (Forge, FML). One jar for all of them.
2. Restart the server.
3. Chronus does not need a restart: it notices the bridge when the next player joins the server. Its log then says `Server <name>: Minecraft <version>, with ChronusBridge`.

There is nothing to configure.

If a JVM refuses to let the bridge attach itself at runtime (rare: some hardened JVMs), start the server with the bridge as a Java agent instead:

```
java -javaagent:plugins/ChronusBridge.jar -jar server.jar nogui
```

## Commands

None.

## Permissions

None.

## How it works

The bridge hooks the server's own packet read and write methods. It finds them by their shape, not by name, so it works with every mapping and every mod. Only connections that start with Chronus's greeting are affected; players who connect to the server directly, and server list pings, are left alone. On such a connection the bridge wraps each packet the server sends in a frame (`length, type, data`) and reports how many client bytes the server has read. Chronus then knows the packet boundaries in both directions without parsing a single modded packet, and switches the player at a boundary.

## Building from source

Built with a JDK 8, as Java 6 bytecode for old servers:

```
mvn package        # gives target/ChronusBridge.jar
```

## License

Copyright (C) 2026 Evius. Licensed under the GNU General Public License v3.0, see [LICENSE](LICENSE). Part of [Chronus](https://github.com/Petaki224/Chronus), the proxy for Minecraft 1.2.5 to 1.6.4.
