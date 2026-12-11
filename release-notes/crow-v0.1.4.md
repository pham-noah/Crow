# Crow 0.1.4

This one is about the name on the tin.

**The app calls itself Crow everywhere** — About, notifications, the updater, imports, the welcome
screen — and the launcher icon is a crow in flight instead of a play button. About names me as the
maintainer and has a row back to Flow, so the credit sits where you'd look for it.

The donation screen says what it is: Flow's Open Collective and its author's Patreon, not mine.

**The updater actually works now.** Two bugs: it compared `crow-v0.1.3` as text against `0.1.3`,
decided nothing was newer, and never offered a release; and it only recognised the upstream's APK
names, so it would have grabbed the wrong build anyway. It now reads the version out of any tag and
matches this repo's `Crow-<version>-<abi>.apk` / `Crow-<version>-universal.apk` by ABI. If a release
has no build for your device, it offers nothing rather than the wrong one.

Downloads still land in `Download/Flow` — that folder is shared with earlier installs and renaming it
would hide your existing files.
