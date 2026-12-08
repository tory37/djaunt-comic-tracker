"""Give each issue of a list its release week.
usage: assign.py LIST START END > dates.tsv   (issues it can't place go to stderr)
Dates come from weekly shipping lists (weeks.tsv, dcn.tsv), then DC's forecasts (fill.tsv),
then manual.tsv. floor.tsv gives a series' earliest possible date. Within a series, issue numbers must come out in order, which picks the right
run when an old one used the same numbers."""
import sys,re,os,collections,datetime as D
sys.path.insert(0,'.')
from match import *
from listlib import ongoing
lst,start,end=sys.argv[1],sys.argv[2],sys.argv[3]
idx=load_weeks()
its=items(open(lst,encoding='utf-8').read())
# a list still coming out also has the issues ongoing.tsv adds to it
extra=[i for i,_ in ongoing(os.path.basename(lst)[:-4])]
if extra: its.append({'title':'(ongoing.tsv)','notes':[],'section':[],'issues':extra})
def tsv(p):
    return [l.rstrip('\n').split('\t') for l in open(p,encoding='utf-8') if l.strip() and not l.startswith('#')] if os.path.exists(p) else []
alias={r[0]:r[1:] for r in tsv('alias.tsv')}
manual={r[0]:r[1] for r in tsv('manual.tsv')}
floor={r[0]:r[1] for r in tsv('floor.tsv')}   # series that reused an old run's name and numbers: no date before this
def days(a,b): return (D.date.fromisoformat(b)-D.date.fromisoformat(a)).days
cands={}
for it in its:
    for i in it['issues']:
        if i in manual or i in cands: continue
        n,num,yr=list_key(i)
        def look(p): return sorted(d for nn in [n]+alias.get(n,[]) for d in idx.get((p+nn,num),[]) if start<=d<=end and (yr is None or d[:4]>=str(yr)))
        good,weak=look(''),look('?')
        # a forecast date counts only if no shipping list has the issue within two months after it
        weak=[w for w in weak if not any(0<days(w,g)<=60 for g in good)]
        cands[i]=sorted(set(good+weak))
# per series, in issue order: each issue takes its earliest date not before the previous issue's
series=collections.defaultdict(list)
for i in cands:
    s,num=i.rsplit(' #',1)
    if re.fullmatch(r'[1-9][0-9]*',num): series[s].append((int(num),i))
chosen={}
for s,v in series.items():
    prev=max(start,floor.get(s,start))
    for _,i in sorted(v):
        ok=[d for d in cands[i] if d>=prev]
        if ok: chosen[i]=ok[0]; prev=ok[0]
for i,c in cands.items():
    if i not in chosen and c and not re.search(r'#[1-9][0-9]*$',i): chosen[i]=c[0]   # #0, #23.1 and the like
for it in its:
    for i in it['issues']:
        if i in manual: print(f'{i}\t{manual[i]}\tmanual')
        elif i in chosen:
            later=[d for d in cands[i] if d!=chosen[i]]
            print(f'{i}\t{chosen[i]}\t'+('also:'+','.join(later) if later else ''))
        else: print(i,file=sys.stderr)
