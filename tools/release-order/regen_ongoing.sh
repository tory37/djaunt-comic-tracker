#!/bin/bash
# Dates and rebuilds the lists still coming out (DC All In, Absolute Universe) from the shipping
# data, ongoing.tsv and outside.tsv. Issues it can't date go to *_miss.txt: most aren't out yet.
cd "$(dirname "$0")"
R=../../app/src/test/resources/lists-0.1.34
python3 -I assign.py $R/all-in.txt 2022-06-01 2099-12-31 > ai_dates.tsv 2> ai_miss.txt
python3 -I assign.py $R/absolute.txt 2024-06-01 2099-12-31 > ab_dates.tsv 2> ab_miss.txt
python3 -I gen_weeks.py cfg_allin && python3 -I gen_weeks.py cfg_absolute
# Critic scores for All In's books outside continuity, fetched again as reviews come in.
python3 -I scores.py --refresh all-in.txt
python3 -I find_new.py --misses
