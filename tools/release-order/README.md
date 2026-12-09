# Release-order tools

Scripts that put a built-in list into DC's release order, one line per week.
Run them from this folder with Python 3.

- `fetch.sh START END` downloads ComicList's weekly "DC Comics" shipping lists
  (archived on GoCollect) for every Wednesday from START to END into `raw/`,
  which isn't kept. `python3 parse_raw.py raw` turns them into `weeks.tsv`:
  one line per item, `date<TAB>title as listed`.
- `parse_dcn.py` turns DC Comics News's weekly pull lists (from its WordPress
  API, July 2019 to July 2020) into `dcn.tsv`, which counts like `weeks.tsv`.
- `fetch_cbr.sh WEDNESDAY... >> cbr.tsv` gets Comic Book Roundup's weekly DC
  release pages, for weeks the ComicList archive lacks (it ends in February
  2026). `cbr.tsv` counts like `weeks.tsv`.
- `fill.tsv` has weeks missing from the archive, taken from DC's extended
  forecasts (`parse_fc.py`). They count for less than `weeks.tsv`.
- `alias.tsv` maps a series name in the lists to the names shops listed it
  under (tab-separated). `manual.tsv` gives dates for issues the shipping lists
  don't have, with the reason. `floor.tsv` gives the earliest date for a series
  that reused an older run's name and numbers (Lucifer).
- `assign.py LIST START END > dates.tsv` gives every issue in LIST its release
  week and prints the ones it can't find.
- `check.py DATES` prints issues out of order or far apart within a series, to
  catch a date from the wrong run.
- `gen_weeks.py cfg_new52` (or `cfg_rebirth`, `cfg_infinite`, `cfg_dawn`, `cfg_allin`, `cfg_absolute`) builds a list from its dates and
  the last list in reading order, and writes the list and its upgrade rules
  (`n52_rules.json`, `rb_rules.json`, `if_rules.json`, `dd_rules.json`,
  `ai_rules.json`, `ab_rules.json`), which are appended to the list's
  `.upgrade.json`. Each `cfg_*.py` holds that list's header, month notes,
  crossovers, issue notes and fixes to the source list.
- `outside.tsv` adds the DC Black Label and Elseworlds books the source lists
  lack to each list's "Outside Continuity" section, by the date their first
  issue came out (`list<TAB>date<TAB>title<TAB>notes...`).
- `unrelated.tsv` names books left out of a list because they have nothing to do with
  the DC Universe (the Sandman Universe line, Hanna-Barbera books, Black Label books with no DC
  characters). `gen_weeks.py` drops them from the source list and `outside.tsv`.
- `listlib.uncredit()` strips the credits the source lists carry in their notes ("Added: not on
  Comic Book Herald's list." and the like): `gen_weeks.py` runs every note through it, because the
  sources are named once, in `app/src/main/assets/sources.txt`. Never write a source into a note.
- `scores.py [--refresh] LIST.txt...` gives every book in a built list's
  outside-continuity sections a critic score note, which the app shows as a
  badge: the average of its issues' critic scores on Comic Book Roundup, read
  from the series pages. Run it after `gen_weeks.py`. `cbr_series.tsv` maps
  series names to Comic Book Roundup pages (found by trying likely page names;
  fix wrong or missing ones by hand), and `cbr_issues.tsv` keeps the issue
  scores, so a rebuild gives the same list until `--refresh` fetches them again.

To rebuild the finished eras' lists with fresh scores:

    for c in cfg_new52 cfg_rebirth cfg_infinite cfg_dawn; do python3 -I gen_weeks.py $c; done
    python3 -I scores.py --refresh new-52.txt dc-rebirth.txt infinite-frontier.txt dawn-of-dc.txt
    python3 -I install.py new-52:n52_rules.json dc-rebirth:rb_rules.json infinite-frontier:if_rules.json dawn-of-dc:dd_rules.json

For DC Rebirth:

    python3 -I assign.py ../../app/src/test/resources/lists-0.1.30/dc-rebirth.txt 2016-01-01 2026-12-31 > rb_dates.tsv
    python3 -I gen_weeks.py cfg_rebirth

For Infinite Frontier:

    python3 -I assign.py ../../app/src/test/resources/lists-0.1.32/infinite-frontier.txt 2020-06-01 2026-12-31 > if_dates.tsv
    python3 -I gen_weeks.py cfg_infinite

For Dawn of DC:

    python3 -I assign.py ../../app/src/test/resources/lists-0.1.34/dawn-of-dc.txt 2022-06-01 2026-12-31 > dd_dates.tsv
    python3 -I gen_weeks.py cfg_dawn

For DC All In and the Absolute Universe, which are still coming out, the `/update`
Claude Code skill (`.claude/skills/update/SKILL.md`) runs these:

- `fetch_new_weeks.sh` appends the weeks since the newest in `cbr.tsv`.
- `find_new.py --write` adds later issues of the lists' series to `ongoing.tsv` and prints
  everything else (new series, specials) to be decided by hand.
- `ongoing.tsv` holds the issues those lists get beyond their source lists.
- `regen_ongoing.sh` dates both lists and rebuilds them, and fetches All In's critic scores
  again; issues not out yet have no date and are left out.
- `install.py all-in:ai_rules.json absolute:ab_rules.json` puts them in the app with their upgrade
  information: rules built now replace older ones for the same week, and rules for lines the new
  list drops are removed.
