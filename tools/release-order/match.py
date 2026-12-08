import re,sys,collections,json
sys.path.insert(0,'.')
from listlib import items
def norm(s):
    s=s.lower().replace('&',' and ').replace('’',"'")
    s=re.sub(r"'s\b","s",s); s=re.sub(r"(?<![0-9])\.|\.(?![0-9])","",s); s=re.sub(r"[^a-z0-9#. ]"," ",s)
    w=[x for x in s.split() if x not in('the',)]
    return ' '.join(w)
def ship_key(entry):
    e=re.sub(r'\([^)]*\)','',entry)          # cover / of-N notes
    m=re.match(r'(.*?)#\s*([0-9]+(?:\.[0-9]+)?|½|1/2)\b(.*)',e)
    if not m: return None
    name,num=m.group(1),m.group(2).replace('1/2','½')
    return norm(name).strip(), num
def list_key(issue):
    name,num=issue.rsplit(' #',1)
    yr=re.search(r'\((\d{4})\)',name); name=re.sub(r'\s*\(\d{4}\)','',name)
    return norm(name).strip(), num, int(yr.group(1)) if yr else None
def load_weeks(paths=('weeks.tsv','dcn.tsv','cbr.tsv','fill.tsv')):
    idx=collections.defaultdict(list)   # (name,num)->[dates]
    import os
    for p,l in ((p,l) for p in paths if os.path.exists(p) for l in open(p,encoding='utf-8')):
        d,e=l.rstrip('\n').split('\t',1)
        if p.endswith('fill.tsv'): e=e+' (not verified by Diamond)'
        if re.search(r'printing|facsimile|dollar comics|director.s cut|special edition$|\bptg\b|signed|cgc|graded|dynamic forces|remarked|sketch',e,re.I) and 'Special Edition' not in e: continue
        k=ship_key(e)
        if k and 'not verified by Diamond' in e: k=('?'+k[0],k[1])
        if k and d not in idx[k]: idx[k].append(d)

    for k in idx: idx[k].sort()
    return idx
