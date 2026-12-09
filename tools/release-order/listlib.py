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

def ongoing(list_id, path='ongoing.tsv'):
    """(issue, note) pairs added to a list still coming out, in the order they were added."""
    out=[]
    for l in open(path,encoding='utf-8'):
        if not l.strip() or l.startswith('#'): continue
        r=l.rstrip('\n').split('\t')
        if r[0]==list_id: out.append((r[1], r[2] if len(r)>2 and r[2] else None))
    return out

def last_week(path='cbr.tsv'):
    """The newest week in the shipping data, e.g. 'December 2, 2026', for a list's "up to" note."""
    import datetime as D
    d=max(l.split('\t')[0] for l in open(path,encoding='utf-8') if l.strip())
    x=D.date.fromisoformat(d); return f"{x.strftime('%B')} {x.day}, {x.year}"

def outside_books(list_id, path='outside.tsv'):
    """Books outside continuity that the source list lacks (Black Label, Elseworlds), from
    outside.tsv: list<TAB>first date<TAB>title<TAB>note<TAB>note... Returns (date, title, notes)."""
    import os
    if not os.path.exists(path): return []
    out=[]
    for l in open(path,encoding='utf-8'):
        if not l.strip() or l.startswith('#'): continue
        lid,d,t,*notes=l.rstrip('\n').split('\t')
        if lid==list_id: out.append((d,t,[n for n in notes if n]))
    return out

def unrelated(list_id, path='unrelated.tsv'):
    """Titles of books left out of a list because they have nothing to do with the DC Universe."""
    import os
    if not os.path.exists(path): return set()
    return {l.split('\t')[1] for l in open(path,encoding='utf-8')
            if l.strip() and not l.startswith('#') and l.split('\t')[0]==list_id}


# The lists name their sources in one place, the app's and website's Sources page
# (app/src/main/assets/sources.txt), not in each line's notes. These patterns strip the credits the
# source lists carry into their notes.
CREDITS = [
    (re.compile(r"Added: not on [^.]*?'s list\.\s*"), ''),
    (re.compile(r",? placed here by Comic Book Herald\."), '.'),
    (re.compile(r"#\d+ on CBR's top 100 comics of (\d{4})\."), r'One of the best comics of \1.'),
    (re.compile(r"On (?:Comic Book Herald|CBR)'s (?:list of the )?(?:\d+ )?best DC comics of (\d{4})\."), r'One of the best DC comics of \1.'),
    (re.compile(r"(Critic score: [^\n]*?) on Comic Book Roundup\."), r'\1.'),
]


def uncredit(note):
    """A note without the source credits in CREDITS, or '' if nothing else is left."""
    for pat, rep in CREDITS:
        note = pat.sub(rep, note)
    return note.strip()


def uncredit_text(text):
    """A list's text with every note run through uncredit(), and notes left empty dropped."""
    out = []
    for l in text.split('\n'):
        if l.startswith('> '):
            n = uncredit(l[2:])
            if not n: continue
            l = '> ' + n
        out.append(l)
    return '\n'.join(out)
