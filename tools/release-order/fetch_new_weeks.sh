#!/bin/bash
# Appends to cbr.tsv every week of Comic Book Roundup's DC releases after the newest one it has,
# up to today. Prints the weeks it got. Weeks not out yet are left for the next run.
cd "$(dirname "$0")"
last=$(cut -f1 cbr.tsv | sort | tail -1)
d=$(date -d "$last 7 day" +%F); today=$(date +%F); got=()
while [[ "$d" < "$today" ]]; do   # a week is fetched the day after it comes out, when its list is complete
  rows=$(./fetch_cbr.sh "$d")
  [[ -z "$rows" ]] && { echo "$d: nothing listed yet, stopping"; break; }
  printf '%s\n' "$rows" >> cbr.tsv; got+=("$d"); echo "$d: $(wc -l <<<"$rows") issues"
  d=$(date -d "$d 7 day" +%F)
done
echo "new weeks: ${#got[@]}"
