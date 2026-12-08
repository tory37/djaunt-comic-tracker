# Release-order tools

Scripts that put a built-in list into DC's release order, one line per week.
Run them from this folder with Python 3.

- `fetch.sh START END` downloads ComicList's weekly "DC Comics" shipping lists
  (archived on GoCollect) for every Wednesday from START to END into `raw/`,
  which isn't kept. `python3 parse_raw.py raw` turns them into `weeks.tsv`:
  one line per item, `date<TAB>title as listed`.
- `fill.tsv` has weeks missing from the archive, taken from DC's extended
  forecasts (`parse_fc.py`). They count for less than `weeks.tsv`.
- `alias.tsv` maps a series name in the lists to the names shops listed it
  under (tab-separated). `manual.tsv` gives dates for issues the shipping lists
  don't have, with the reason.
- `assign.py LIST START END > dates.tsv` gives every issue in LIST its release
  week and prints the ones it can't find.
- `gen_n52.py` builds the New 52 list from `n52_dates.tsv` and the 0.1.28 list,
  and writes `new-52.txt` and `n52_rules.json` (the upgrade rules for its weeks).
