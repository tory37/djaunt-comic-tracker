import sys,re,json,collections,datetime as D
sys.path.insert(0,'.')
from listlib import items,key_for
SRC='../../app/src/test/resources/lists-0.1.28/new-52.txt'  # the last version in Comic Book Herald's order
text=open(SRC,encoding='utf-8').read()
its=items(text)
dates={};why={}
for l in open('n52_dates.tsv',encoding='utf-8'):
    i,d,n=l.rstrip('\n').split('\t'); dates[i]=d; why[i]=n
DUP={'Justice League: Darkseid War #1':'Justice League: Darkseid War Special #1'}
def outside(it): return any('utside continuity' in n for n in it['notes']) or (it['section'] and it['section'][0].startswith('37.1) Injustice'))
main=[it for it in its if not outside(it)]
rest=[it for it in its if outside(it)]
order=[];holder=collections.defaultdict(list)
for it in main:
    for i in it['issues']:
        j=DUP.get(i,i)
        holder[j].append(key_for(it['title']))
        if j not in order: order.append(j)
pos={i:k for k,i in enumerate(order)}
wk=collections.defaultdict(list)
for i in order: wk[dates[i]].append(i)
def wname(d): dt=D.date.fromisoformat(d); return f"Week of {dt.strftime('%B')} {dt.day}, {dt.year}"
# events: name -> (first, last) month, from issue selections
def span(sel):
    ds=sorted(dates[i] for i in order if sel(i)); return ds[0][:7],ds[-1][:7]
def item_span(title):
    it=next(x for x in main if x['title']==title); ds=sorted(dates[DUP.get(i,i)] for i in it['issues']); return ds[0][:7],ds[-1][:7]
def num(i): 
    try: return float(i.rsplit('#',1)[1])
    except: return -1
def ser(i): return i.rsplit(' #',1)[0]
EV=[]
def ev(name,s): EV.append((name,)+s)
ev('The Night of the Owls (Batman titles)',item_span('Batman: The Night of the Owls'))
ev('The Culling (Teen Titans, Superboy, Legion Lost)',item_span('The Culling: Rise of the Ravagers'))
ev('Zero Month: a #0 origin issue for every series',('2012-09','2012-09'))
ev('Rotworld (Animal Man, Swamp Thing)',item_span('Rotworld'))
ev('Rise of the Third Army (Green Lantern titles)',item_span('Green Lantern: Rise of the Third Army'))
ev('Death of the Family (Batman titles)',item_span('The Joker: Death of the Family'))
ev('Throne of Atlantis (Justice League, Aquaman)',span(lambda i:(ser(i)=='Justice League' and 15<=num(i)<=17) or (ser(i)=='Aquaman' and 15<=num(i)<=16)))
ev("H'el on Earth (Superman titles)",item_span("Superman: H'el on Earth"))
ev('Wrath of the First Lantern (Green Lantern titles)',item_span('Green Lantern: Wrath of the First Lantern'))
ev('Zero Year (Batman #21–33)',span(lambda i:ser(i)=='Batman' and 21<=num(i)<=33))
ev('Trinity War (Justice League titles)',item_span('Justice League: Trinity War'))
ev("Villains Month: issues taken over by villains, numbered like #23.1",('2013-09','2013-09'))
ev('Forever Evil',span(lambda i:ser(i)=='Forever Evil'))
ev('Forever Evil: Blight (Justice League Dark, Constantine, Pandora, Phantom Stranger)',item_span('Forever Evil: Blight'))
ev('Lights Out (Green Lantern titles)',item_span('Green Lantern: Lights Out'))
ev('Krypton Returns (Superman titles)',item_span('Superman: Krypton Returns'))
ev('Gothtopia (Batman titles)',item_span('Batman: Gothtopia'))
ev('Red Daughter of Krypton (Supergirl, Red Lanterns)',item_span('Red Daughter of Krypton'))
ev('Batman Eternal, weekly',span(lambda i:ser(i)=='Batman Eternal'))
ev('Superman: Doomed (Superman titles)',item_span('Superman: Doomed'))
ev('The New 52: Futures End, weekly',span(lambda i:ser(i)=='The New 52: Futures End'))
ev('Robin Rises (Batman and Robin)',item_span('Robin Rises'))
ev('The Multiversity',span(lambda i:ser(i).startswith('The Multiversity')))
ev('Futures End Month: issues set five years later, numbered Futures End #1',('2014-09','2014-09'))
ev('Godhead (Green Lantern titles)',item_span('Green Lantern/New Gods: Godhead'))
ev('Endgame (Batman titles)',item_span('The Joker: Endgame'))
ev('Convergence, while the regular series pause for two months',span(lambda i:ser(i).startswith('Convergence')))
ev('The Darkseid War (Justice League)',span(lambda i:(ser(i)=='Justice League' and 40<=num(i)<=50) or ser(i).startswith('Justice League: Darkseid War')))
ev('Batman and Robin Eternal, weekly',span(lambda i:ser(i)=='Batman and Robin Eternal'))
ev('Robin War (Batman titles)',item_span('Robin War'))
ev('The Final Days of Superman (Superman titles)',item_span('Superman: The Final Days of Superman'))
MANUAL={
 '2011-08':['The New 52 begins: Justice League #1 came out the same day as Flashpoint #5.'],
 '2011-09':['The other 51 new #1 issues come out this month, 12 or 13 a week.'],
 '2012-05':['The "Second Wave": six new series replace six cancelled ones.'],
 '2012-09':['The "Third Wave" of new series starts this month.'],
 '2015-06':['"DC You": a wave of new series and new directions for old ones, after Convergence.'],
 '2016-05':['DC Universe: Rebirth #1 came out on May 25, 2016. It starts the DC Rebirth list.'],
 '2016-06':['From here on, DC Rebirth series come out alongside the last New 52 issues below. They are in the DC Rebirth list.'],
}
months=collections.OrderedDict()
for d in sorted(wk): months.setdefault(d[:7],[]).append(d)
out=[]
H=[ '# The New 52',
 "> The New 52 in the order DC released it, week by week, from Justice League #1 on August 31, 2011 to the last delayed issues in 2017. Each line is one week of new comics (they came out on Wednesdays), with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect), with DC's own listings for the few weeks missing from the archive. Issues out the same week are in Comic Book Herald's reading order.",
 "> The issues are Comic Book Herald's New 52 list (https://www.comicbookherald.com/reading-dc-comics/new-52-reading-order/), with the series it skipped added, checked against Comic Book Treasury, Storytelling DB, Crushing Krisis and Wikipedia.",
 "> Series are the 2011–2016 runs unless a year is given. Search DC Universe Infinite for the series name and pick that run, e.g. Batman (2011-2016). Where two runs in this era share a name, the year is given, e.g. Teen Titans (2014).",
 "> Stand-alone stories outside continuity, and the Injustice: Gods Among Us series, are at the end as books. They don't affect the main story, so they can be read at any time or skipped.",
 "> Previously: Flashpoint. Next: DC Rebirth.",
]
out+=H
rules=[];year=None
SPECIAL={}
for l in open('manual.tsv',encoding='utf-8'):
    i,d,r=l.rstrip('\n').split('\t')
    if r.startswith('Free Comic Book Day'): SPECIAL[i]='Given away on '+r+'.'
    elif r.startswith('never sold'): SPECIAL[i]=r[0].upper()+r[1:]+'.'
for m,ws in months.items():
    y=m[:4]
    if y!=year: out+=['',f'## {y}']; year=y
    dt=D.date.fromisoformat(m+'-01')
    out+=['',f"### {dt.strftime('%B')} {dt.year}"]
    notes=list(MANUAL.get(m,[]))
    st=[e[0] for e in EV if e[1]==m and e[2]!=m]
    one=[e[0] for e in EV if e[1]==m and e[2]==m]
    en=[e[0] for e in EV if e[2]==m and e[1]!=m]
    for e in one:
        notes.append(e+'.' if 'Month' in e else 'Crossover this month: '+e+'.')
    if st: notes.append('Starting: '+'; '.join(st)+'.')
    if en: notes.append('Ending: '+'; '.join(en)+'.')
    out+=['> '+n for n in notes]
    for d in ws:
        iss=sorted(wk[d],key=lambda i:pos[i])
        out.append(wname(d)); out.append('> In order: '+' → '.join(iss))
        for i in iss:
            if i in SPECIAL: out.append('> '+i+': '+SPECIAL[i])
        need=[]
        for i in iss:
            for k in holder[i]:
                if k not in need: need.append(k)
        rules.append({'key':key_for(wname(d)),'any':[need]})
# outside continuity, as books, unchanged
lines=text.splitlines()
def block(title):
    k=lines.index(title); b=[title]
    for l in lines[k+1:]:
        if l.startswith('>'): b.append(l)
        else: break
    return b
out+=['','## Outside Continuity',"> Stand-alone stories from the same years, picked because they won or were nominated for awards, made best-of-the-year lists or were very well reviewed. Each is one book, listed in the order it started coming out."]
oc=[it for it in rest if not it['section'][0].startswith('37.1')]
oc.sort(key=lambda it:min(dates[i] for i in it['issues']))
for it in oc: out+=block(it['title'])
out+=['','## Injustice: Gods Among Us','> Set in the world of the Injustice video game, where Superman becomes a tyrant. Not part of the main story, but a big part of DC\'s output during the New 52.']
for it in rest:
    if it['section'][0].startswith('37.1'): out+=block(it['title'])
open('new-52.txt','w',encoding='utf-8').write('\n'.join(out)+'\n')
json.dump(rules,open('n52_rules.json','w'),indent=0)
print(len(wk),'weeks',len(months),'months',len(order),'issues in weeks',sum(len(i['issues']) for i in rest),'outside')
