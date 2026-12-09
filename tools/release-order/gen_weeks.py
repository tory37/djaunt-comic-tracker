"""Build a list in release order, one line per week, from a dates file and a settings module.
usage: gen_weeks.py cfg_new52   (writes OUT and RULES named in the settings)"""
import sys,re,json,collections,datetime as D,importlib
sys.path.insert(0,'.')
from listlib import items,key_for,ongoing,outside_books,parse_line,unrelated,uncredit_text
C=importlib.import_module(sys.argv[1])
text=open(C.SRC,encoding='utf-8').read()
its=items(text)
# books with nothing to do with the DC Universe (unrelated.tsv) are left out
CUT=unrelated(getattr(C,'ID',''))
its=[it for it in its if it['title'] not in CUT]
assert not CUT-{it['title'] for it in items(text)}-{t for d,t,n in outside_books(getattr(C,'ID',''))}, 'unrelated.tsv names a book the list lacks'
dates={}
for l in open(C.DATES,encoding='utf-8'):
    i,d,*_=l.rstrip('\n').split('\t'); dates[i]=d
DUP=getattr(C,'DUP',{}); RENAME=getattr(C,'RENAME',{})
dates.update(getattr(C,'EXTRA_DATES',{}))
main=[it for it in its if not C.outside(it)]
rest=[it for it in its if C.outside(it)]
# Books outside.tsv adds (Black Label and Elseworlds books the source list lacks) go in the first
# sorted tail section, by the date in outside.tsv.
added=[]
for d,t,notes in outside_books(getattr(C,'ID','')):
    if t in CUT: continue
    iss=[x for n in notes for x in (parse_line(n) or [])]
    added.append({'title':t,'notes':notes,'section':['(added)'],'issues':iss,'date':d})
order=[];holder=collections.defaultdict(list)
for it in main:
    for i in it['issues']:
        if i in getattr(C,'DROP',()): continue   # issues that don't exist
        j=DUP.get(i,i)
        k=key_for(it['title'])
        if k not in holder[j]: holder[j].append(k)
        if j not in order: order.append(j)
# EXTRA: issues the source list leaves out, each placed after an issue it has
for i,after in getattr(C,'EXTRA',[]): order.insert(order.index(after)+1,i)
# A list still coming out (ONGOING) also gets the issues ongoing.tsv adds, each after the last issue
# of its series (or at the end), and leaves out issues that aren't out yet: they have no date.
ONGOING=getattr(C,'ONGOING',False)
NOTE=dict(getattr(C,'ISSUE_NOTES',{}))
if ONGOING:
    for i,note in ongoing(C.ID):
        if i in order: continue
        ser=i.rsplit(' #',1)[0]
        same=[k for k,x in enumerate(order) if x.rsplit(' #',1)[0]==ser]
        order.insert(same[-1]+1 if same else len(order),i)
        if note: NOTE[i]=note
    order=[i for i in order if i in dates]
pos={i:k for k,i in enumerate(order)}
# Issues are grouped by calendar week (Monday to Sunday). Most weeks have one release day; when
# sources give two (DC moved new comics to Tuesdays in 2020), the week is named for the commoner one.
def monday(d): x=D.date.fromisoformat(d); return (x-D.timedelta(days=x.weekday())).isoformat()
byweek=collections.defaultdict(list)
for i in order: byweek[monday(dates[i])].append(i)
wk={}
for m,iss in byweek.items():
    c=collections.Counter(dates[i] for i in iss)
    wk[min(c,key=lambda d:(-c[d],d))]=iss
def wname(d): dt=D.date.fromisoformat(d); return f"Week of {dt.strftime('%B')} {dt.day}, {dt.year}"
class Ctx:
    def num(self,i):
        try: return float(i.rsplit('#',1)[1])
        except: return -1
    def ser(self,i): return i.rsplit(' #',1)[0]
    def span(self,sel):
        ds=sorted(dates[i] for i in order if sel(i)); return ds[0][:7],ds[-1][:7]
    def item_span(self,title):
        it=next(x for x in main if x['title']==title); ds=sorted(dates[DUP.get(i,i)] for i in it['issues'] if i not in getattr(C,'DROP',()) and DUP.get(i,i) in dates); return ds[0][:7],ds[-1][:7]
EV=C.events(Ctx())
months=collections.OrderedDict()
for d in sorted(wk): months.setdefault(d[:7],[]).append(d)
out=list(C.HEADER); rules=[]; year=None
for m,ws in months.items():
    y=m[:4]
    if y!=year: out+=['',f'## {y}']; year=y
    dt=D.date.fromisoformat(m+'-01')
    out+=['',f"### {dt.strftime('%B')} {dt.year}"]
    notes=list(C.MONTH_NOTES.get(m,[]))
    for e in EV:
        if e[1]==m and e[2]==m: notes.append(e[0]+'.' if 'Month' in e[0] else 'Crossover this month: '+e[0]+'.')
    st=[e[0] for e in EV if e[1]==m and e[2]!=m]
    en=[e[0] for e in EV if e[2]==m and e[1]!=m]
    if st: notes.append('Starting: '+'; '.join(st).rstrip('.')+'.')
    if en: notes.append('Ending: '+'; '.join(en).rstrip('.')+'.')
    out+=['> '+n for n in notes]
    for d in ws:
        iss=sorted(wk[d],key=lambda i:pos[i])
        out.append(wname(d)); out.append('> In order: '+' → '.join(RENAME.get(i,i) for i in iss))
        for i in iss:
            if i in NOTE: out.append('> '+RENAME.get(i,i)+': '+NOTE[i])
        need=[]
        for i in iss:
            for k in holder[i]:
                if k not in need: need.append(k)
        # a week of only added issues is new, so it starts unread
        if need: rules.append({'key':key_for(wname(d)),'any':[need]})
lines=text.splitlines()
def block(title):
    k=lines.index(title); b=[title]
    for l in lines[k+1:]:
        if l.startswith('>'): b.append(l)
        else: break
    return b
first_sorted=next((name for name,note,sel,sort in C.TAIL if sort),None)
assert first_sorted or not added, 'outside.tsv adds books to a list with no sorted tail section'
for name,note,sel,sort in C.TAIL:
    group=[it for it in rest if sel(it)]+(added if name==first_sorted else [])
    if sort: group.sort(key=lambda it:it.get('date') or min((dates.get(i,'9999') for i in it['issues']),default='9999'))
    out+=['',f'## {name}']+(['> '+note] if note else [])
    for it in group: out+=[it['title']]+['> '+n for n in it['notes']] if 'date' in it else block(it['title'])
assert sum(1 for it in rest for name,note,sel,sort in C.TAIL if sel(it))==len(rest), 'a kept book is in no tail section'
open(C.OUT,'w',encoding='utf-8').write(uncredit_text('\n'.join(out))+'\n')
json.dump(rules,open(C.RULES,'w'))
print(len(wk),'weeks',len(months),'months',len(order),'issues in weeks',sum(len(i['issues']) for i in rest),'kept as books')
