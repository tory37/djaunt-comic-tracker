#!/bin/bash
# Comic Book Roundup's weekly DC release pages, for weeks ComicList's archive doesn't have.
# usage: fetch_cbr.sh WEDNESDAY... >> cbr.tsv   (date<TAB>issue as listed)
for d in "$@"; do
  page=$(curl -s --max-time 40 "https://comicbookroundup.com/comic-books/release-dates/$d/dc-comics")
  grep -o '<a href="/comic-books/reviews/dc-comics/[^"]*">[^<]*#[^<]*</a>' <<<"$page" \
    | sed 's/.*>\([^<]*\)<.*/\1/' | python3 -I -c 'import sys,html; [print(html.unescape(l.strip())) for l in sys.stdin]' \
    | sort -u | sed "s/^/$d\t/"
  sleep 1
done
