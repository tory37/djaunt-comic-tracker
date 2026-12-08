"""Assign each issue of a list a release week. usage: assign.py LIST.txt START END > dates.tsv ; unmatched to stderr"""
import sys,re,collections
sys.path.insert(0,'.')
from match import *
lst,start,end=sys.argv[1],sys.argv[2],sys.argv[3]
idx=load_weeks()
its=items(open(lst,encoding='utf-8').read())
alias={}
for l in open('alias.tsv',encoding='utf-8') if __import__('os').path.exists('alias.tsv') else []:
    if l.strip() and not l.startswith('#'):
        a,*b=l.rstrip('\n').split('\t'); alias[a]=b
manual={}
for l in open('manual.tsv',encoding='utf-8') if __import__('os').path.exists('manual.tsv') else []:
    if l.strip() and not l.startswith('#'):
        a,b=l.rstrip('\n').split('\t')[:2]; manual[a]=b
for it in its:
    for i in it['issues']:
        if i in manual: print(f'{i}\t{manual[i]}\tmanual'); continue
        n,num,yr=list_key(i)
        def look(p): return sorted(d for nn in [n]+alias.get(n,[]) for d in idx.get((p+nn,num),[]) if start<=d<=end and (yr is None or d[:4]>=str(yr)))
        import datetime as D
        good,weak=look(''),look('?')
        ds=sorted(set(good+weak))
        if ds and ds[0] not in good:
            later=[g for g in good if 0<(D.date.fromisoformat(g)-D.date.fromisoformat(ds[0])).days<=60]
            if later: ds=[later[0]]+[d for d in ds if d!=later[0]]
        if not ds: print(i,file=sys.stderr); continue
        note='multi:'+','.join(ds) if len(ds)>1 else ''
        print(f'{i}\t{ds[0]}\t{note}')
