> **Discontinued.** No further releases or fixes — Crow stops here.
> If you want to keep working on it, fork it.

<div align="center">

# Crow

### A YouTube and YouTube Music client for Android, with recommendations that stay on your phone.

<p>
  <a href="https://github.com/pham-noah/Crow/releases/latest"><b>Download APK</b></a>
</p>

<p>
  Android 8.0+ · Jetpack Compose · Material 3 · GPL-3.0
</p>

</div>

---

## What this is

Crow is a fork of [Flow](https://github.com/Flow-Tube/Flow) by [A-EDev](https://github.com/A-EDev),
kept by [pham-noah](https://github.com/pham-noah). Flow is a privacy-first YouTube client with a
recommendation engine that runs entirely on the device; Crow keeps that engine and the rest of the
client, and changes what I need day to day.

Package: `io.github.phamnoah.crow` · builds: `Crow-<version>-arm64-v8a.apk`, `Crow-<version>-universal.apk`

## What Crow changes

- The player's quick row (comments, captions, chapter, speed, quality) is yours: order it, hide what
  you don't use, and preview the row inside the sheet before you leave it.
- Captions sit one tap away in that row and light up while subtitles are on.
- Google sign-in sync reads the account feed the way YouTube actually serves it now
  (`lockupViewModel`), so subscriptions, likes and history import instead of coming back empty.
- The updater checks this repository's releases and matches this repository's APK names.

## Install

Download the latest APK from [Releases](https://github.com/pham-noah/Crow/releases/latest) and install
it. `universal` runs on any device; the ABI split is smaller. Release builds are built and signed by
CI (`.github/workflows/crow-release.yml`), so one install can be updated over the next.

## Build

```sh
./gradlew assembleGithubDebug     # local build, debug key by design
./gradlew assembleGithubRelease   # what the release workflow runs
```

## Credits

Crow is Flow with my changes on top, and most of what makes it good is Flow.

- **[Flow](https://github.com/Flow-Tube/Flow)** by **[A-EDev](https://github.com/A-EDev)** - the client
  Crow is forked from, including FlowNeuro, the on-device recommendation engine. Credit for the
  application, its design and that engine belongs to them.
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** - where the data extraction
  began, and the source of the relative-date word lists the app still ships.
- **[PipePipe](https://codeberg.org/NullPointerException/PipePipe)** - SABR and InnerTube playback
  implementation, and its [developer docs](https://priveetee.github.io/Docs-PipePipe/).
- **[MetroList](https://github.com/MetrolistGroup/Metrolist)** - the hybrid music fetching approach,
  lyrics handling, and some icon references.
- **[LibreTube](https://github.com/LibreTube/LibreTube)** - SponsorBlock and DeArrow handling, and some
  icon references.
- **ExoPlayer / Media3**, **Jetpack Compose**, **Material Design 3** - playback and the UI toolkit.

## License

GPL-3.0, the same licence Crow inherits from Flow. See [License](License).

**Copyright (c) 2025-2026 A-EDev** for Flow. Crow's changes (c) 2026 pham-noah.

Because it is GPLv3, anything built from this source stays open source, including the
`FlowNeuroEngine` algorithm.
