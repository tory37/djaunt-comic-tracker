import re
NUM=r'(?:[0-9][0-9A-Za-z.]*|½)'; DASH=r'\s*[–—-]\s*#?'; RANGE=rf'#{NUM}(?:{DASH}{NUM})?'
SEG=re.compile(rf'^([^#]+?)\s+({RANGE}(?:,\s*{RANGE})*)$'); PART=re.compile(rf'^#({NUM})(?:{DASH}({NUM}))?$')
SMALL=set("a an and at by de for from in into is no of off on or out over the to up vs who with featuring al el la le von van".split())
def series_ok(n):
    for raw in re.split(r'[ /:]',n):
        w=raw.strip("()!?,.'’\"-")
        if w and w[0].islower() and w==w.lower() and w not in SMALL: return False
    return True
def parse_line(note):
    t=note.strip()
    if t.startswith('In order:'): t=t[9:].strip()
    if '#' not in t: return None
    segs=[s.strip() for s in (t.split('→') if '→' in t else t.split(';'))]
    out=[]
    for s in segs:
        m=SEG.search(s)
        if not m: return None
        ser=m.group(1).strip()
        if not series_ok(ser): return None
        for part in m.group(2).split(','):
            p=PART.search(part.strip())
            if not p: return None
            a,b=p.group(1),p.group(2)
            if not b: out.append(f'{ser} #{a}'); continue
            if not (a.isdigit() and b.isdigit()) or int(b)<=int(a): return None
            out+= [f'{ser} #{n}' for n in range(int(a),int(b)+1)]
    return out
def items(text):
    """list of dicts: title, notes, section path, issues"""
    res=[];sec=[];cur=None;head=[]
    for l in text.splitlines():
        if not l.strip(): continue
        if l.startswith('# '): continue
        if l.startswith('##'):
            lvl=len(l)-len(l.lstrip('#')); name=l.lstrip('#').strip()
            sec=sec[:lvl-2]+[name]; cur=None; continue
        if l.startswith('>'):
            if cur is not None: cur['notes'].append(l[1:].strip())
            continue
        cur={'title':l.strip(),'notes':[],'section':list(sec)}; res.append(cur)
    for it in res:
        seen=[]
        for n in it['notes']:
            for x in parse_line(n) or []:
                if x not in seen: seen.append(x)
        it['issues']=seen
    return res

def key_for(title):
    s=title.lower().replace('&',' and ')
    s=re.sub(r"[’'`]","",s); s=re.sub(r'[^a-z0-9#.]+',' ',s)
    s=re.sub(r'(?<![0-9])\.|\.(?![0-9])',' ',s); s=re.sub(r'#\s+','#',s)
    out=[];letters=''
    for tok in [t for t in s.split(' ') if t and t!='the']:
        if len(tok)==1 and tok.isalpha(): letters+=tok
        else:
            if letters: out.append(letters); letters=''
            out.append('vol' if tok=='volume' else tok)
    if letters: out.append(letters)
    return ' '.join(out)
