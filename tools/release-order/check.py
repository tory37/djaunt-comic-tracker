"""Sanity checks on a dates file: big gaps inside a series."""
import sys,collections,datetime as D
rows=[l.rstrip('\n').split('\t') for l in open(sys.argv[1])]
by=collections.defaultdict(list)
for i,d,*_ in rows:
    s,n=i.rsplit(' #',1)
    try: by[s].append((float(n),d,i))
    except: pass
for s,v in by.items():
    v.sort()
    for a,b in zip(v,v[1:]):
        gap=(D.date.fromisoformat(b[1])-D.date.fromisoformat(a[1])).days
        if b[1]<a[1] and a[0]!=0 and b[0]!=0 and a[0]==int(a[0]) and b[0]==int(b[0]): print('ORDER',a[2],a[1],b[2],b[1])
        elif gap>100 and 'Annual' not in s and 'Special' not in s: print('GAP',a[2],a[1],b[2],b[1])
print('years',sorted(collections.Counter(r[1][:4] for r in rows).items()))
