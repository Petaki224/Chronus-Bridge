# Changelog

Changes per version. The GitHub release of a version shows its part of this file.

## 0.2.0

A memory leak fix, FML 1.3.2 support, and link version 2 for the staff login of [Chronus](https://github.com/Petaki224/Chronus) 0.2.0. Update Chronus first, then the bridges.

**New**
- Link version 2: also takes out `/staff`, and after Chronus's `capture` message the next chat line (a staff password), so the server never sees it. Needs Chronus 0.2.0; Chronus 0.1.0 asks to update the older one.

**Fixed**
- Memory leak: every player who left stayed in memory (the connection map kept a strong reference to its own key). Now released when the player leaves.
- FML 1.3.2: the bridge did not start (FML gives the mod no code source, so it could not find its own jar). It now finds the jar through its own class file.
- FML 1.3.2: at every disconnect the server logged a SEVERE error (a NullPointerException in FML's `ModLoaderConnectionHandler`), and the connection handlers after it, other mods' too, never heard of the disconnect. FML 1.3.2 gives every ModLoader mod such a handler, and on a server it fails. The bridge's ModLoader class (`mod_ChronusBridge`, for Forge 1.2.5) needs none: the bridge takes its own out again. Later FML versions are not changed.

**Security and build**
- The attach jars are unpacked to a new private temporary folder (random name, only the server's user can read it), removed when the server stops. Before, a fixed folder in the shared temp directory let another user of the machine plant a jar.
- The version is set in `pom.xml` only; Maven fills it into `plugin.yml`, `mcmod.info` and the code.
- 38 unit tests, run on every build; a failing test stops the release.
- All Maven plugins pinned; the GitHub workflow is split into a read-only build job and a release job. The release text comes from this file.

**Code**
- `Bridge` split into smaller classes (`Connection`, `OriginalCode`, `ClientPackets`), with comments.

**Docs**
- README: Java 8 or newer is needed (it said Java 6), and why the jar is Java 6 bytecode.
- README: link versions, and the capture of a staff password.

## 0.1.0

First release.
