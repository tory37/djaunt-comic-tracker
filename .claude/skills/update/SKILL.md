---
name: update
description: Bring the reading lists that are still coming out (DC All In and the Absolute Universe) up to date with the newest weeks of DC comics — new issues of their series and new series that belong in them — then test, release and push. Use when the user says /update or asks to update the ongoing lists with new comics.
---

# Update the ongoing lists

DC All In (`all-in`) and the Absolute Universe (`absolute`) are built-in lists in DC's release
order, one line per week. Each update adds the weeks that came out since the last one. Everything
runs from `tools/release-order/` (its README explains the tools); run Python there with `-I`.

Work through the steps in order. Tell the user what you found before releasing.

## 1. Fetch the new weeks

```
cd tools/release-order && ./fetch_new_weeks.sh
```

It appends Comic Book Roundup's weekly DC release pages to `cbr.tsv`, from the week after the
newest it has to yesterday. If it reports no new weeks, tell the user the lists are up to date and
stop. If comicbookroundup.com is blocked, the environment's network needs that host; say so and
stop rather than working around it.

## 2. Find what's new

```
python3 -I find_new.py --write
```

- `NEXT` lines are later issues of series a list already has. `--write` adds them to
  `ongoing.tsv`. Skim them: a jump in numbering or an odd name means a wrong match; fix the line in
  `ongoing.tsv`.
- `NEW` lines are everything else. Decide each one yourself (step 3).

## 3. Decide the new books

For each `NEW` line, decide where it belongs, add it to `ongoing.tsv` as
`list<TAB>Series Name #N<TAB>note` (the note is optional and shows under the week; it never names a source site, since
those are credited once, in `app/src/main/assets/sources.txt`), or skip it.
Once a series is in `ongoing.tsv`, its later issues come as `NEXT` automatically.

- **DC All In**: new ongoing series and minis set in the main DC Universe, crossover tie-ins,
  specials, annuals and one-shots of the main line. An annual or special of a series in the list
  goes in.
- **Absolute Universe**: Absolute titles and their specials and annuals.
- **DC Black Label and DC Elseworlds books** go in All In's "Outside Continuity" section as one
  book each, with a critic score badge. Add a line to `outside.tsv`:
  `all-in<TAB>first issue's date<TAB>Book Title<TAB>Series Name #1–N<TAB>Outside continuity: one sentence on what it is.`
  (N is the number of issues solicited; the date is the #1's week in `cbr.tsv`). Its later issues
  need nothing more. Check the label with a web search for the solicitation, or Wikipedia's "List
  of current DC Comics publications", which groups limited series by imprint. `find_new.py` keeps
  listing a book's later issues as `NEW` until it's in `outside.tsv`; after that, ignore them.
- **Skip**: reprints, facsimile editions, second printings and Giant/Treasury reprints; other
  stories outside continuity that aren't Black Label or Elseworlds (list notable ones for the user
  instead of adding them); kids', all-ages and licensed books (Batman & Scooby-Doo, DC x Sonic and
  the like); Vertigo, even when it's horror under the Black Label banner; and anything with nothing
  to do with the DC Universe (no DC characters, its own world, no crossover), such as Black Label
  books like The Nice House on the Lake or Hanna-Barbera books like The Flintstones.
- **Unsure?** Search the web for the issue's solicitation, and check whether Comic Book Herald's DC
  Next Level guide (https://www.comicbookherald.com/reading-dc-comics/dc-next-level-reading-order/)
  or Comic Book Treasury's Absolute guide (https://www.comicbooktreasury.com/dc-absolute-universe-reading-order/)
  places it. Those sites sometimes refuse automated requests (403): then rely on web search, and
  don't try to get around the block. If it's still unclear, ask the user.
- **A first run over a long stretch** (`find_new.py SINCE`) also lists every book the reading guides
  chose to leave out. Those were decided already: only add what started after the guides were made.
- **Names**: write the series as the lists do, `Series Name #N`, with the run's year in parentheses
  only when another run of that name is in the list, e.g. `Batman (2025) #16`. If the shipping
  data spells it differently, add the list's name and the shop's name to `alias.tsv`.

## 4. Rebuild

```
./regen_ongoing.sh
```

It dates every issue, rebuilds `all-in.txt` and `absolute.txt` here, and fetches the critic
scores of All In's outside-continuity books again from Comic Book Roundup (`scores.py`, about a
minute). Then:

- `scores.py` prints each series it had to look up (`Series -> publisher/page`). `-` means it
  found no page: find the book on comicbookroundup.com by searching the web, and put its page
  (e.g. `dc-comics/superman-the-stranger-(2026)`) in `cbr_series.tsv`. A book with no reviews yet
  says "Critic score: none yet" and gets its badge once it's reviewed.

- `LATE` lines name an issue that has no date although a later issue of its series does. That's
  usually a spelling difference: fix it with `alias.tsv`, or with `manual.tsv` (`issue<TAB>date<TAB>reason`,
  from DC's on-sale date) for a special the shipping data lists under another title. Rerun until
  no `LATE` lines remain. Other undated issues (in `ai_miss.txt`, `ab_miss.txt`) just aren't out yet.
- Compare each rebuilt list with the app's (`diff all-in.txt ../../app/src/main/assets/lists/all-in.txt`).
  New weeks should be added at the end, and earlier weeks should stay the same. If an earlier week
  changed, find out why before going on.
- If a new crossover or event starts, add it to `events()` in `cfg_allin.py` or `cfg_absolute.py`
  so its months say "Starting"/"Ending"; a milestone (a relaunch, a #1 of a flagship) can get a
  line in `MONTH_NOTES`. Rebuild after changing them.

## 5. Install and test

```
python3 -I install.py all-in:ai_rules.json absolute:ab_rules.json
cd ../.. && ./gradlew -q testDebugUnitTest --offline
```

`install.py` copies the lists into `app/src/main/assets/lists/` and records the old version so
phones upgrade with their progress kept. Check the results in
`app/build/test-results/testDebugUnitTest/*.xml` (set `ANDROID_HOME` if Gradle can't find the SDK).
Fix any failure before releasing.

## 6. Release

From the repository root, as this repo always releases:

1. Commit everything (the lists, their `.upgrade.json`, `tools/release-order` data including
   `cbr_series.tsv` and `cbr_issues.tsv`) with a message that says which weeks were added, how
   many issues, and which new series and outside-continuity books.
2. `scripts/publish-release.sh --commit` builds the APK, rebuilds the website in `docs/` from the
   new lists, and commits both as "Update APK to X".
3. Amend that commit's message with a short what's-new for the user (e.g. "DC All In and the
   Absolute Universe now go up to <newest week>, with <new series> added.").
4. Push to main: `git push origin HEAD:main` (and the current branch, if it isn't main).

Then tell the user: the new weeks, the new series you added, anything you skipped that they might
want, the Black Label and Elseworlds books you added with their scores, and anything you weren't
sure about.
