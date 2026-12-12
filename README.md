# Djaunt Comic Tracker

An Android app for working through comic reading orders, with lists that are
easy to customise: every list is just plain text, one comic per line.

**Website:** every list is also published as a web page, with a download
button for the app: <https://tory37.github.io/djaunt-comic-tracker/>. It's
built from the same list files by `site/build.py` into `docs/`, which GitHub
Pages serves from the main branch (Settings → Pages: Deploy from a branch,
`main`, `/docs`). `scripts/publish-release.sh --commit` rebuilds it with every
release; after changing only the site, run `python3 site/build.py` and commit
`docs/`.

It comes with a **library** of reading orders to pick from (a new phone starts at it, with
nothing added yet), and you can make your own. The library's shelves:

- **DC Prime Continuity**: a *super list* made of the six eras of the main DC Universe below,
  from Flashpoint to today, read one after another. Add it whole (it brings its eras) or just
  the eras you want.
- **Absolute Universe**: DC's separate Absolute line.

A super list is made of other lists (`@list <id>` lines, see the list format). It has no comics
of its own: it shows each of its lists with its progress, adds them up, and says what's up next
across all of them. Ticking a comic in a list counts for every super list it's in, and when a
built-in era gets new weeks, the super list has them too.

The lists in the library:

| List | What's in it |
|---|---|
| **Flashpoint** | Road to Flashpoint lead-ins and the 61-issue Flashpoint checklist in four parts. |
| **The New 52** | The whole New 52 era (2011–2016) in release order: 280 weeks from Justice League #1 to the last issues in 2016, then stand-alone stories and Injustice: Gods Among Us as books. |
| **DC Rebirth** | 2016–2021, from DC Universe: Rebirth #1 to Dark Nights: Death Metal, in release order: 255 weeks with crossovers like The Button, Dark Nights: Metal and The Joker War, then stand-alone stories and Injustice 2 as books. |
| **Infinite Frontier** | 2021–2023 in release order: 135 weeks of Future State, Fear State, The Shadow War, Dark Crisis on Infinite Earths and Lazarus Planet, then stand-alone stories as books. |
| **Dawn of DC** | 2023–2024 in release order: 108 weeks of Knight Terrors, Gotham War, Beast World, House of Brainiac and Absolute Power, then stand-alone stories as books. |
| **DC All In** | 2024 on, in release order: every week of Act I, the DC K.O. crossover and Act II (the Next Level) so far, then stand-alone stories as books. |
| **DC Prime Continuity** | A super list of the six eras above, in order. |
| **Absolute Universe** | The separate Absolute line (Absolute Batman, Superman, Wonder Woman, Flash…) in release order, every week so far, to read alongside DC All In. |

Flashpoint's epilogue, later stories where the Flashpoint world comes back, is
where it falls in reading order: DC Universe: Rebirth #1, The Button and
Batman #50 in DC Rebirth, and Flashpoint Beyond in Infinite Frontier.

Each line has a note listing the single issues it covers, in reading order, so
you can read them on DC Universe Infinite or anywhere else that sells single
issues. An issue that's in two books is listed only the first time you meet it,
and an event's issues are listed only with the event.

Every list is in DC's release order, one line per week of new comics, sorted
into years and months, with the crossovers running each month noted. Release
weeks come from comic shops' weekly shipping lists (ComicList, archived on
GoCollect, to February 2026; DC Comics News for 2019–2020; and Comic Book
Roundup's weekly release pages for the weeks the archive lacks and everything
since), checked against DC's own listings. Issues never sold on their own,
cancelled or digital-only, are where they first came out, with a note. DC All
In and the Absolute Universe are still coming out: each update adds the new
weeks, with new issues and new series that belong in them (the `/update` Claude
Code skill in `.claude/skills/update`).

Which issues each era includes, and their order within a week, come from the
reading guides: [Comic Book Herald](https://www.comicbookherald.com) for
Flashpoint and the New 52 (its gaps filled after checking it against Comic Book
Treasury, Storytelling DB, Crushing Krisis, Comic Book Reading Orders and
Wikipedia's list of collected editions), and
[Comic Book Treasury](https://www.comicbooktreasury.com)'s era guides from DC
Rebirth on, with issue-by-issue orders for crossovers from Comic Book Herald or
Comic Book Treasury's event guides, and Comic Book Herald for DC All In's Act
II. The lists themselves don't credit their sources line by line: they're named once, in
`app/src/main/assets/sources.txt`, which the app shows as its Sources screen (in the menu) and
the website as its Sources page. Update that file when a source changes.

From the New 52 on, each list also has the era's DC Universe stories outside
the main continuity, at the end of the list as books: DC Black Label and DC
Elseworlds books, plus other out-of-continuity books
picked for an award or nomination, a best-of-the-year list or very strong
reviews. Each book has a critic score badge: the average of its issues' critic
scores on [Comic Book Roundup](https://comicbookroundup.com), out of 10, green
from 8, yellow from 6, red below. They can be read at any time or skipped.

## Features

- **A home screen with what you'd want to see outright:** a *Now reading* card with the list
  you read last and its next week, with each of that week's issues to tick off as you read them
  (the next week takes its place once they're all ticked, with an undo), *All read* for the
  whole week, and *Open list* to carry on right where you left off. Other lists you've started
  are a tap away under it. Below: your pace, weeks in a row and the timeline of eras, and the
  badge you earned last and the ones you're closest to.
- **Your lists** (the big button under the search box on the home screen): every reading order
  with its progress and what's up next. New lists, importing and the list menus are here.
- Tap a comic to mark it read; progress bars per list, section and event.
- **Up next** jumps straight to the first unread comic (and the list opens there).
- Collapsible sections and event groups; tick an event's box to mark all its issues.
- Search within a list, and hide comics you've already read.
- Long-press a comic → *Mark read up to here* (handy when you start partway through).
- Long-press a section header → mark the whole section read/unread.
- **Read on DC Universe Infinite:** the book button on each line lists its issues
  in order; tap one to copy its name and open the DC app, then paste it into the
  app's search. Without the DC app, the website's search opens in the browser
  instead. Android shows its own "copied" popup; it can be ignored. The line
  remembers the issue you opened last.
- **Search every list** (the search box at the top of the home screen) for any comic, down to the single issues in each
  week's notes: "Batman 50" or "Doomsday Clock". Tap one to open its list at that week.
- **Follow a series** (list ⋮ → *Follow a series*): just one series' issues through a list, in
  release order, ticked off one by one. Type a name to follow every series with it in, e.g.
  "Batman" for Batman, Batman/Superman, All-Star Batman… A month with a crossover running says so,
  with the whole week a tap away. Ticking every issue of a week ticks the week.
- **Your progress** (the chart button, or the pace and badge cards on the home screen): your pace (issues a week over the last
  four weeks, leaving out marks made all at once to catch up), all the eras on one timeline with
  where you are, and when you'll finish each at that pace. Plus badges:
  finishing eras and crossovers, issues read, weeks in a row, big weeks and stories outside
  continuity. All worked out from the dates comics were marked read, so nothing new is stored.
- **Home-screen widget**: what's up next in the list you're reading, how far along it you are, and
  a ✓ READ button that marks it without opening the app.
- **The library** (Home → ⋮, or Your lists → ⋮): every built-in reading order, to add (or add
  again after deleting it).
- **Make your own lists, three ways** (*New list*, or ⋮ → *Edit* on any list):
  - **Build**: a list as lines to tap and edit, move and delete. *+ Comic* searches DC Universe
    Infinite as you type (or add it as typed, a run like `Batman (2016) #1-12` included);
    *+ Section* and *+ Group* add headings and event reading orders. For a super list, *+ List*
    picks one of your lists or one from the library.
  - **Text**: the plain-text list format below.
  - **JSON**: see [JSON](#json). Switching between modes converts the list; a list saved
    unchanged keeps its text exactly, so a built-in list keeps getting updates.
- Duplicate, reorder, share (as text or JSON) and delete lists. Import a list from a `.txt` or
  `.json` file.
- **Saved on the phone**, always. **Sync & backup** (optional, free) keeps a copy in your own
  **Google Drive** (one tap: sign in with Google) or a secret **GitHub gist** (editable in a
  browser), backed up and shared between phones.
- Back up and restore all lists and progress to a file (Home → ⋮).
  Import a list from Your lists → ⋮.
- Updates itself: a popup offers each new build (see [Installing](#installing)).
- Light and dark themes.

## Sync & backup

Lists and progress are always saved on the phone (and in Android's own backup). Home → ⋮ →
*Sync & backup* adds a copy somewhere else, which also keeps several phones in step. Either:

- **Google Drive** (recommended): tap *Connect Google Drive*, pick a Google account and allow
  access. Everything is kept in one file in Drive's *app data folder*: a hidden folder in the
  user's own Drive that only this app can open (the `drive.appdata` scope: the app can't see
  anything else in the Drive). It costs the developer nothing however many people use it, since it
  lives in each user's own Drive. Another phone signed in to the same Google account joins in. To
  delete it: Google Drive's settings → Manage apps → Comic Tracker → Delete hidden app data.
- **GitHub gist** (for editing lists in a browser): the steps below.

Both keep the same files and sync the same way (`SyncStore`, with `DriveClient` and
`GistClient`); a phone syncs to one at a time. Switching from one to the other copies the phone's
lists and progress to the new place.

### Google Drive setup (once, by the developer)

Google needs to know the app before it lets it into anyone's Drive. Nothing secret goes in the
app: Google recognises it by its package name and signing key. In the
[Google Cloud console](https://console.cloud.google.com/), with the Google account that will own
the app:

1. Create a project (e.g. "Djaunt Comic Tracker").
2. *APIs & Services → Library*: enable the **Google Drive API**.
3. *Google Auth Platform* (the OAuth consent screen): fill in *Branding* (app name, support email,
   logo, privacy policy link), set *Audience* to **External**, and under *Data Access* add the
   scope `https://www.googleapis.com/auth/drive.appdata`. While the app is in *Testing*, only the
   Google accounts listed as test users can connect (up to 100); *Publish app* opens it to everyone.
   `drive.appdata` doesn't count as a sensitive scope, so publishing needs Google's brand check
   but no security review. Check the console's *Verification Center* for what it still asks for.
4. *Clients → Create client → Android*: package name `com.djaunt.comictracker`, and the SHA-1 of
   the signing key. For the key committed in `app/debug.keystore`, which signs every build now:
   `02:FF:0E:DC:F4:2F:0E:A8:8F:FC:FC:DC:BC:12:B0:AE:05:0C:9B:CC`
   (`keytool -list -v -keystore app/debug.keystore -storepass android`). When the app moves to a
   private key, or to Google Play (which re-signs apps), add an Android client for each of those
   keys' SHA-1s too.

Until that's done, *Connect Google Drive* says sync isn't set up for this version of the app, and
GitHub still works.

### GitHub gist

Sync & backup → *Use GitHub instead*. The app walks you through it:

1. **Create token on GitHub** opens GitHub's token page with only the `gist`
   scope ticked. Pick an expiration, generate, copy. (A fine-grained token with
   *Gists: read and write* works too.)
2. Paste it into the app and tap **Connect**. The first phone creates a secret
   gist called "Comic Tracker"; any other phone connected to the same GitHub
   account finds it and joins in.

After that it's automatic: changes sync a few seconds after you make them, when
the app opens, and when you leave it. The cloud icon on the home screen shows
the state; tap it for details or *Sync now*.

What's in the gist:

| File | What it is |
|---|---|
| `flashpoint.txt`, `new-52.txt`, `dc-rebirth.txt`…, `<your-list>.txt` | One file per list, in the list format below. Edit them on gist.github.com, or add a new `.txt` to add a list. |
| `comic-tracker.json` | List order, and when each comic was marked read or unread. |

How conflicts are handled:

- **Read/unread** merges comic by comic; the newest mark wins. Reading on two
  phones never loses anything.
- **Lists**: a change on one side beats no change on the other. If two phones
  edit the same list before syncing, the one that syncs last wins. The gist
  keeps every earlier version under *Revisions*.
- Deleting a list deletes it everywhere, unless another phone edited it first.
- A built-in list synced by an older version of the app is brought up to date,
  keeping its progress, and the update is synced back.
- A built-in list that's new in an app update isn't lost to a gist made by an
  older version of the app: the first phone with the update adds it to the gist.

To skip the merge and make one side an exact copy of the other, use **Push**
(the gist becomes a copy of this phone) or **Pull** (this phone becomes a copy
of the gist) on the sync screen. Both show when each side was last changed, and
warn if the side being replaced has changes the other doesn't have.

The token is stored only on the phone, outside Android's backup. It can only
reach your gists. A secret gist isn't listed anywhere, but anyone with its link
can read it.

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

A super list links other lists instead, by id (a built-in list's id, e.g. `new-52`, or a
list's own id), each with optional notes:

```
# My DC
@list new-52
> Notes about this part.
@list dc-rebirth
```

Read status is matched by title (ignoring case, punctuation, "&" vs "and",
"Vol." vs "Volume" and "The"), so you can reorder or tidy a list without losing
progress. Renaming a comic outright resets its ✓. If two *different* comics
share a title (e.g. two series' #15s), add the year, e.g. `Teen Titans (2014) #15`.

## JSON

Lists can be shared, imported and edited as JSON as well. The app writes:

```json
{
  "format": "djaunt-reading-list", "version": 1,
  "title": "My list", "notes": ["What it is."],
  "entries": [
    {"type": "section", "title": "2016"},
    {"type": "comic", "title": "Batman #1", "notes": ["In order: Batman #1 → Nightwing #1"]},
    {"type": "group", "title": "Night of the Owls", "comics": [{"title": "Batman #7"}]}
  ],
  "lists": [{"ref": "flashpoint", "notes": []}]
}
```

and reads lists made elsewhere: a bare array of comic names, or an object with a `title` or
`name` and its comics under `entries`, `comics`, `issues` or `items`, each a name or an object
with a `title` or `name` (and optional `notes`). Ranges like `"Batman #1-12"` work as in text.
The text format stays the one that's stored and synced; JSON is converted to it
([`ListJson.kt`](app/src/main/java/com/djaunt/comictracker/model/ListJson.kt)).

## Built-in lists

The bundled lists live in [`app/src/main/assets/lists/`](app/src/main/assets/lists/).
To ship a new built-in list, drop a `.txt` file there, add its name to `BuiltInLists.eras` (or
`superLists`) and to a shelf in `BuiltInLists.shelves` in
[`Repository.kt`](app/src/main/java/com/djaunt/comictracker/data/Repository.kt).
It appears in the library. Phones that already have the app get it on their own only if a super
list they have links to it (a new era added to DC Prime Continuity, say), or if it's a new super
list whose lists they all have; otherwise it waits in the library. A built-in list you delete
stays deleted until you add it from the library again.

When an app update changes a built-in list, your copy is updated the next time
the app opens, as long as you haven't edited it. Your progress comes with it:
for example, a book that's now one line counts as read if you'd read all of its
issues. If you have edited the list, ⋮ → *Reset to original list* gets the new
version and carries your progress over the same way. Changing a bundled list
therefore needs a `<name>.upgrade.json` next to it: the SHA-256 of every earlier
version (trailing whitespace trimmed) under `previous`, and under `rules` which
new lines count as read once all the lines in any one of their `any` sets were
read (see [`ListUpgrade.kt`](app/src/main/java/com/djaunt/comictracker/data/ListUpgrade.kt)).

## Installing

On your phone, download the APK and open it. You'll need to allow "Install unknown
apps" for your browser.

**Updates after that come through the app.** When it opens (at most every half
hour) it checks [releases/VERSION](releases/VERSION) on GitHub and, if there's a
newer build, asks *New version! Install it now?* with what's new (from the
"Update APK to …" commit messages). Home → ⋮ → *Check for updates* checks by hand.
The first time, Android asks you to allow Comic Tracker to install apps; after
that, Android 12+ may install later updates without asking again. This needs the
repo to be public: the app reads it without a token.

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

Look: a modern DC-style look (night-sky mastheads, one bright blue, tall
condensed capitals, cut corners, and a colour for each era, the same on the
website) built from small Compose pieces in
`app/src/main/java/com/djaunt/comictracker/ui/theme/Comic.kt`. Fonts:
[Bebas Neue](https://github.com/dharmatype/Bebas-Neue) for headings and
[Barlow](https://github.com/jpt/barlow) for text, both under the
SIL Open Font License (copies in `app/src/main/assets/licenses/`).

Brand: it's a Djaunt app. The dragon and the wordmark come unchanged from the
[Djaunt branding repo](https://github.com/tory37/djaunt-branding) (`brand/logo/`, the one-colour
versions), coloured to match the app's blue: as Android vector drawables in
`app/src/main/res/drawable/` (`djaunt_dragon`, `djaunt_wordmark`, the launcher icon) and as SVGs
in `site/logo/`, which the website inlines so CSS colours them.

Stack: Kotlin, Jetpack Compose (Material 3), Navigation Compose,
kotlinx.serialization, OkHttp (for the GitHub and Google Drive APIs), Google Play services'
Identity API (Google sign-in for Drive). Lists and progress are
stored in a single JSON file in the app's private storage. Android's
auto-backup includes it. The sync settings are kept separately in `sync.json`,
which auto-backup skips.

Sync code is in `app/src/main/java/com/djaunt/comictracker/sync/`:
`SyncMerge` (the pure three-way merge), `SyncStore` (where to sync to), `DriveClient` (Google
Drive's REST API) with `GoogleDriveAuth` (Google sign-in, through Google Play services),
`GistClient` (GitHub API) and `SyncManager` (when to sync, settings). `SyncIntegrationTest` and
`DriveSyncTest` run two simulated phones against a fake GitHub and a fake Google Drive.
