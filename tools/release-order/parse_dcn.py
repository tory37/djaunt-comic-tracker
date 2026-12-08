"""DC Comics News "Pull Box" posts (WordPress JSON) -> date<TAB>title lines, for weeks ComicList's archive lacks."""
import json,re,html,sys,datetime as D
for p in json.load(open(sys.argv[1],encoding='utf-8')):
    t=html.unescape(p['title']['rendered'])
    m=re.search(r'Pull (?:Box|List)(?: For)? (\d+)-(\d+)-(\d+)',t)
    if not m: continue
    mo,dy,yr=map(int,m.groups()); yr+=2000 if yr<100 else 0
    d=D.date(yr,mo,dy).isoformat()
    body=html.unescape(re.sub(r'<[^>]+>','\n',p['content']['rendered']))
    L=[l.strip() for l in body.split('\n') if l.strip()]
    on=False
    for l in L:
        if l.upper().startswith('COMICS'): on=True; continue
        if on and (l.startswith('Variant') or l.startswith('DCN') or l.upper().startswith('MERCHANDISE') or l.upper().startswith('COLLECTED') or l.upper().startswith('GRAPHIC')): on=False; continue
        if on and '#' in l: print(f"{d}\t{re.sub(r' *\$[0-9.]+$','',l)}")
