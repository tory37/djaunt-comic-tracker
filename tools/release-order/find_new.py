"""Finds issues in the shipping data that the lists still coming out don't have yet.
usage: find_new.py [SINCE] [--write]   SINCE defaults to the newest week the shipped lists have
       find_new.py --misses           only checks the issues the lists name but couldn't date
NEXT  a later issue of a series a list already has: --write adds it to ongoing.tsv
NEW   anything else (a new series, a special, an annual): decide by hand where it belongs
LATE  an issue a list names that has no date although a later issue of its series has one:
      usually a name the shipping data spells differently (fix with alias.tsv or manual.tsv)"""
import sys,re,os,collections
sys.path.insert(0,'.')
from listlib import items,ongoing
from match import norm,list_key,ship_key,load_weeks
LISTS={'all-in':'ai','absolute':'ab'}
SRC='../../app/src/test/resources/lists-0.1.34/{}.txt'
alias={}
for l in open('alias.tsv',encoding='utf-8'):
    r=l.rstrip('\n').split('\t')
    if len(r)>1 and not l.startswith('#'):
        for a in r[1:]: alias[a]=r[0]
have={}; series={}   # (norm name, num) -> list ; norm name -> (list, list's series name, highest number)
for lid in LISTS:
    iss=[i for it in items(open(SRC.format(lid),encoding='utf-8').read()) for i in it['issues']]+[i for i,_ in ongoing(lid)]
    for i in iss:
        n,num,yr=list_key(i); have[(n,num)]=lid
        s=i.rsplit(' #',1)[0]
        # where two runs share a name, the newest run (by its year) is the one still coming out
        rank=(yr or 0,int(num)) if num.isdigit() else None
        if rank and (n not in series or rank>=series[n][3]): series[n]=(lid,s,int(num),rank)
args=[a for a in sys.argv[1:] if not a.startswith('--')]
def late():
    for lid,p in LISTS.items():
        dated={l.split('\t')[0] for l in open(p+'_dates.tsv',encoding='utf-8')}
        top=collections.defaultdict(int)
        for i in dated:
            s,num=i.rsplit(' #',1)
            if num.isdigit(): top[s]=max(top[s],int(num))
        for l in open(p+'_miss.txt',encoding='utf-8'):
            i=l.strip(); s,_,num=i.rpartition(' #')
            if num.isdigit() and top[s]>int(num): print(f'LATE\t{lid}\t{i}')
if '--misses' in sys.argv: late(); sys.exit()
since=args[0] if args else None
if not since:
    since=max(l.split('\t')[1] for p in LISTS.values() for l in open(p+'_dates.tsv',encoding='utf-8'))
# every issue in the shipping data, by its first date, with a readable title
idx=load_weeks(); shown={}
for p in ('weeks.tsv','dcn.tsv','cbr.tsv'):
    for l in open(p,encoding='utf-8'):
        e=l.rstrip('\n').split('\t',1)[1]; k=ship_key(e)
        if k and k not in shown: shown[k]=re.sub(r'\s*\(.*$','',e)
add=[]
for (n0,num),ds in sorted(idx.items(),key=lambda x:x[1][0]):
    # a number an older run also used has an old date too: what counts is its first date after SINCE
    later=[d for d in ds if d>since]
    if n0.startswith('?') or not later or (n0,num) not in shown: continue
    d=later[0]; t=shown[(n0,num)]
    if re.search(r'\b(TP|HC|OGN|Omnibus|Box Set)\b',t): continue
    n=alias.get(n0,n0)
    if (n,num) in have: continue
    if n in series and num.isdigit() and int(num)>series[n][2]:
        lid,s,_,_=series[n]; add.append((lid,f'{s} #{num}')); print(f'NEXT\t{d}\t{lid}\t{s} #{num}')
    elif ds[0]>since: print(f'NEW\t{d}\t{t}')   # a name or number first seen since SINCE
if '--write' in sys.argv and add:
    with open('ongoing.tsv','a',encoding='utf-8') as f:
        for lid,i in add: f.write(f'{lid}\t{i}\n')
    print(f'added {len(add)} to ongoing.tsv')
