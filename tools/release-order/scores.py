"""Critic scores for the books outside continuity, from Comic Book Roundup.

usage: scores.py [--refresh] LIST.txt...

For each book in a list's outside-continuity sections, finds each of its series on Comic Book
Roundup, reads the critic score of every issue, and writes the book's score as a note:
"Critic score: 8.7/10 from 41 reviews on Comic Book Roundup." The score is the average of its
issues' critic scores (as Comic Book Roundup scores a series), the count the reviews behind them.
The app shows it as a badge. The list file is rewritten in place.

Caches, kept in git so a rebuild gives the same list:
  cbr_series.tsv  series name<TAB>Comic Book Roundup page, publisher/name ('-' if it has none).
                  Found by trying the likely page names; fix a wrong or missing one by hand
                  (e.g. Injustice: Gods Among Us: Year Two is dc-comics/injustice-year-two).
                  An optional third column N says the page lists the digital chapters, N to each
                  printed issue (issue #2 is chapters 3-4 when N is 2), as it does for Injustice.
                  A page name can end in #PREFIX for a series the site files on another
                  series' page: issue #N is then PREFIXN there, e.g. The Bat-Man: Second Knight
                  is dc-comics/the-bat-man-(2024)#second-knight-. For a book with no issues
                  listed (a graphic novel), PREFIX is the whole issue name.
  cbr_issues.tsv  page name<TAB>issue<TAB>critic score<TAB>reviews
Only series not in the caches are fetched, unless --refresh, which fetches every series the
lists use again (scores change as reviews come in)."""
import sys,re,os,subprocess,time,html,datetime as D
sys.path.insert(0,'.')
from listlib import items
from match import load_weeks,norm

OUTSIDE=('Outside Continuity','Injustice: Gods Among Us','Injustice 2')
BASE='https://comicbookroundup.com/comic-books/reviews/'
PUBLISHERS=('dc-comics','vertigo')   # older mature-readers books are filed under Vertigo
# Review notes the score replaces: "Well reviewed (8.8 average).", "(8.4 average from 125 critics)"
REVIEWED=re.compile(r'\s*(?:Very )?[Ww]ell reviewed(?: \([^)]*\))?\.|\s*\(\d+(?:\.\d+)? average[^)]*\)')

def fetch(slug):
    """(status, page) for a series page; status 200 if it exists."""
    r=subprocess.run(['curl','-s','--max-time','40','-w','\n%{http_code}',BASE+slug],capture_output=True,text=True)
    time.sleep(1)
    page,_,code=r.stdout.rpartition('\n')
    return int(code or 0),page

def ratings(page):
    """issue -> (critic score, reviews) from a series page."""
    out={}
    for tr in re.findall(r'<tr>(.*?)</tr>',page,re.S):
        c=re.search(r'class="critic-rating">\s*<div class="review[^"]*"><span>([\d.]+)</span></div>\s*<div class="review-count">(\d+) Review',tr)
        a=re.search(r'href="/comic-books/reviews/[^"/]+/[^"/]+/([^"/]+)"',tr)
        if c and a and int(c.group(2))>0: out[a.group(1)]=(float(c.group(1)),int(c.group(2)))
    return out

def slugify(name):
    s=html.unescape(name).lower().replace('’',"'").replace("'",'').replace('&',' ')
    return re.sub(r'[^a-z0-9]+','-',s).strip('-')

def load(path,n):
    d={}
    if os.path.exists(path):
        for l in open(path,encoding='utf-8'):
            f=l.rstrip('\n').split('\t')
            if len(f)>=n: d.setdefault(f[0],[]).append(f[1:])
    return d

def main(args):
    refresh='--refresh' in args; files=[a for a in args if not a.startswith('--')]
    rows=load('cbr_series.tsv',2)
    series_map={k:v[0][0] for k,v in rows.items()}
    per={k:int(v[0][1]) for k,v in rows.items() if len(v[0])>1}
    issue_rows=load('cbr_issues.tsv',4)
    cache={k:{n:(float(r),int(c)) for n,r,c in v} for k,v in issue_rows.items()}
    weeks=None; fetched=set()
    def first_year(series,nums):
        nonlocal weeks
        m=re.search(r'\((\d{4})\)',series)
        if m: return int(m.group(1))
        if weeks is None: weeks=load_weeks()
        name=norm(re.sub(r'\s*\(\d{4}\)','',series))
        ds=[d for (n,x),dd in weeks.items() if n==name and (not nums or x in nums) for d in dd]
        return int(min(ds)[:4]) if ds else None
    def find(series,nums):
        base=slugify(re.sub(r'\s*\(\d{4}\)','',series))
        y=first_year(series,nums)
        years=[y,y-1,y+1] if y else list(range(D.date.today().year,2010,-1))
        for slug in [f'{p}/{b}' for p in PUBLISHERS for b in [base]+[f'{base}-({yy})' for yy in years]]:
            code,page=fetch(slug)
            if code!=200: continue
            r=ratings(page)
            if nums and not any(n in r for n in nums) and r: continue   # another series of that name
            cache[slug]=r; fetched.add(slug); return slug
        return '-'
    def book_score(it):
        groups={}
        for i in it['issues']:
            s,n=i.rsplit(' #',1)
            if s.endswith(' Annual'): s,n=s[:-7],'annual-'+n   # annuals are on the series' page
            groups.setdefault(s,[]).append(n)
        if not groups: groups={it['title']:[]}   # a graphic novel: score every issue on its page
        vals=[]
        for s,nums in groups.items():
            if s not in series_map:
                series_map[s]=find(s,nums); print(f'{s} -> {series_map[s]}',file=sys.stderr)
            slug,_,prefix=series_map[s].partition('#')
            if slug=='-': continue
            if slug not in cache or (refresh and slug not in fetched):
                code,page=fetch(slug)
                if code==200: cache[slug]=ratings(page); fetched.add(slug)
            r=cache.get(slug,{})
            if s in per and nums:   # printed issues -> digital chapters
                nums=[str((int(n)-1)*per[s]+k) for n in nums if n.isdigit() for k in range(1,per[s]+1)]+[n for n in nums if not n.isdigit()]
            ids=[prefix+n for n in nums] if nums else ([prefix] if prefix else list(r))
            vals+=[r[n] for n in ids if n in r]
        if not vals: return None
        return sum(v for v,_ in vals)/len(vals), sum(c for _,c in vals)
    for f in files:
        text=open(f,encoding='utf-8').read()
        books={it['title']:it for it in items(text) if it['section'] and it['section'][0] in OUTSIDE}
        out=[];cur=None;sec=None;lines=text.split('\n')
        def close():
            if cur is None: return
            sc=book_score(books[cur])
            out.append('> '+(f'Critic score: {sc[0]:.1f}/10 from {sc[1]} review{"s" if sc[1]!=1 else ""} on Comic Book Roundup.'
                              if sc else 'Critic score: none yet on Comic Book Roundup.'))
        for l in lines:
            if l.startswith('## '): close(); cur=None; sec=l[3:].strip()
            elif l and not l.startswith('>') and not l.startswith('#'):
                close(); cur=l.strip() if sec in OUTSIDE else None
            elif l.startswith('>') and cur is not None:
                if l[1:].strip().startswith('Critic score:'): continue
                l=REVIEWED.sub('',l).rstrip()
                if l=='>': continue
            elif not l and cur is not None: close(); cur=None
            out.append(l)
        close()
        open(f,'w',encoding='utf-8').write('\n'.join(out))
        print(f, len(books), 'books scored', file=sys.stderr)
    with open('cbr_series.tsv','w',encoding='utf-8') as w:
        for k in sorted(series_map): w.write(f'{k}\t{series_map[k]}'+(f'\t{per[k]}' if k in per else '')+'\n')
    with open('cbr_issues.tsv','w',encoding='utf-8') as w:
        for s in sorted(cache):
            for n,(r,c) in sorted(cache[s].items(),key=lambda x:(len(x[0]),x[0])): w.write(f'{s}\t{n}\t{r}\t{c}\n')

if __name__=='__main__': main(sys.argv[1:])
