# Release-order tools

Scripts that put a built-in list into DC's release order, one line per week.
Run them from this folder with Python 3.

- `fetch.sh START END` downloads ComicList's weekly "DC Comics" shipping lists
  (archived on GoCollect) for every Wednesday from START to END into `raw/`,
  which isn't kept. `python3 parse_raw.py raw` turns them into `weeks.tsv`:
  one line per item, `date<TAB>title as listed`.
- `parse_dcn.py` turns DC Comics News's weekly pull lists (from its WordPress
  API, July 2019 to July 2020) into `dcn.tsv`, which counts like `weeks.tsv`.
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
- `gen_weeks.py cfg_new52` (or `cfg_rebirth`, `cfg_infinite`) builds a list from its dates and
  the last list in reading order, and writes the list and its upgrade rules
  (`n52_rules.json`, `rb_rules.json`, `if_rules.json`), which are appended to the list's
  `.upgrade.json`. Each `cfg_*.py` holds that list's header, month notes,
  crossovers, issue notes and fixes to the source list.

For DC Rebirth:

    python3 -I assign.py ../../app/src/test/resources/lists-0.1.30/dc-rebirth.txt 2016-01-01 2026-12-31 > rb_dates.tsv
    python3 -I gen_weeks.py cfg_rebirth

For Infinite Frontier:

    python3 -I assign.py ../../app/src/test/resources/lists-0.1.32/infinite-frontier.txt 2020-06-01 2026-12-31 > if_dates.tsv
    python3 -I gen_weeks.py cfg_infinite
