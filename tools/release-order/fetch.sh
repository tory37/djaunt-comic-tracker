#!/bin/bash
cd "${RAW:-$(dirname "$0")/raw}"
d=$1
while [[ "$d" < "$2" || "$d" == "$2" ]]; do
  got=""
  for off in 0 -1 1 2 -2; do
    x=$(date -d "$d $off day" +%F)
    [[ -s "$x.html" ]] && { got=$x; break; }
    [[ -e "$x.none" ]] && continue
    md=$(date -d "$x" +%m-%d-%Y); md2=$(date -d "$x" +%m%d%Y)
    for slug in comiclist-dc-comics-for-$md comiclist-dc-comics-new-releases-for-$md comiclist-dc-comics-new-releases-for-$md2; do
      code=$(curl -s --max-time 40 -o "$x.tmp" -w '%{http_code}' "https://gocollect.com/blog/$slug")
      [[ $code == 403 || $code == 429 ]] && { echo "STOP $code at $x"; exit 1; }
      if [[ $code == 200 ]] && grep -q "ComicList: DC Comics" "$x.tmp"; then mv "$x.tmp" "$x.html"; got=$x; sleep 1; break 2; fi
      rm -f "$x.tmp"; sleep 0.5
    done
    touch "$x.none"
  done
  echo "$d -> ${got:-MISSING}"
  d=$(date -d "$d 7 day" +%F)
done
