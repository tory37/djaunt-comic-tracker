# Comic Tracker

An Android app for working through comic reading orders, with lists that are
easy to customise: every list is just plain text, one comic per line.

It ships with two lists from [Comic Book Herald](https://www.comicbookherald.com):

| List | What's in it |
|---|---|
| **Flashpoint** | Road to Flashpoint lead-ins, the full 61-issue Flashpoint checklist in reading order, and the Rebirth epilogue. |
| **The New 52** | The whole New 52 era (2011–2016) in 39 sections: mostly collected editions, plus issue-by-issue orders for 20 crossover events (Night of the Owls, Throne of Atlantis, Death of the Family, Forever Evil, Robin War…). |

## Features

- Tap a comic to mark it read; progress bars per list, section and event.
- **Up next** jumps straight to the first unread comic (and the list opens there).
- Collapsible sections and event groups; tick an event's box to mark all its issues.
- Search within a list, and hide comics you've already read.
- Long-press a comic → *Mark read up to here* (handy when you start partway through).
- Long-press a section header → mark the whole section read/unread.
- Create, edit, duplicate, reorder, share and delete lists. Import a list from a `.txt` file.
- Back up and restore all lists and progress to a file (Home → ⋮).
- Light and dark themes.

## List format

```
# List title
> A note. Notes attach to the line above them
> (or describe the whole list when they come first).

## Section
### Subsection
Flashpoint #1
Flashpoint: Kid Flash Lost #1-3    ← expands to #1, #2, #3
Batman Vol. 1
> Collects Batman #1-7

Night of the Owls Reading Order:   ← a line ending in ":" starts a group
  Batman #7                        ← indented lines belong to the group
  Nightwing #8

// Lines starting with // are ignored.
```

Read status is matched by title (ignoring case, punctuation, "&" vs "and",
"Vol." vs "Volume" and "The"), so you can reorder or tidy a list without losing
progress. Renaming a comic outright resets its ✓. If two *different* comics
share a title (e.g. two series' #15s), add the year, e.g. `Teen Titans (2014) #15`.

The bundled lists live in [`app/src/main/assets/lists/`](app/src/main/assets/lists/).
To ship a new built-in list, drop a `.txt` file there and add its name to
`BuiltInLists.ids` in [`Repository.kt`](app/src/main/java/com/djaunt/comictracker/data/Repository.kt).

## Installing

On your phone, while logged in to GitHub (the repo is private), download the APK
and open it. You'll need to allow "Install unknown apps" for your browser.

- **Latest committed build:** [releases/comic-tracker.apk](releases/comic-tracker.apk)
  (tap **Download raw file** / the ⋯ menu → Download). Its version is in [releases/VERSION](releases/VERSION).
- **GitHub Releases page:** once releases are being published (see below), the newest
  is always at [releases/latest/download/comic-tracker.apk](https://github.com/tory37/djaunt-comic-tracker/releases/latest/download/comic-tracker.apk).

New releases get published two ways:

- **Automatically:** GitHub Actions builds every push to the default branch and
  publishes a release (`v0.1.<commit count>`), when Actions minutes are available.
- **Manually, without Actions:** `scripts/publish-release.sh` builds locally and
  creates the release through the GitHub API (needs the `gh` CLI, logged in).
  `scripts/publish-release.sh --commit` instead commits the APK to `releases/`.

Every commit gets a higher version number, and all builds are signed with the same
key (`app/debug.keystore`, committed on purpose), so new versions install over
old ones and keep your progress. That key is public, so use a private one before
publishing to the Play Store.

## Building

Requires JDK 17+ and the Android SDK (or just open the project in Android Studio).

```sh
./gradlew testDebugUnitTest   # parser tests + screenshot tests (PNGs in app/build/screenshots)
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

Stack: Kotlin, Jetpack Compose (Material 3), Navigation Compose,
kotlinx.serialization. Lists and progress are stored in a single JSON file in
the app's private storage. Android's auto-backup includes it.
