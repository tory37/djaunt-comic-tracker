SRC='../../app/src/test/resources/lists-0.1.30/dc-rebirth.txt'   # the last version in Comic Book Treasury's order
ID='dc-rebirth'
DATES='rb_dates.tsv'; OUT='dc-rebirth.txt'; RULES='rb_rules.json'
# John Constantine: Hellblazer is from the Sandman Universe line, outside continuity; the rest of
# that line is left out (unrelated.tsv).
def outside(it): return any('utside continuity' in n for n in it['notes']) or it['section'][0]=='Injustice 2' or it['title'].startswith('John Constantine: Hellblazer')
# The source list calls the Lazarus Contract Special 'Teen Titans (2016) Annual #1'; the real
# Teen Titans Annual #1 came out in January 2019 and is added where it belongs.
LAZ='Titans: The Lazarus Contract Special #1'; TTA='Teen Titans (2016) Annual #1'
DUP={TTA:LAZ,
 # there is no Shade #13: Shade, the Changing Girl Vol. 2 finishes with the Milk Wars special
 'Shade, The Changing Girl #13':'Shade, The Changing Girl/Wonder Woman Special #1'}
EXTRA_DATES={LAZ:'2017-05-31',TTA:'2019-01-30'}
EXTRA=[(TTA,'Mysteries of Love in Space #1')]
DIGITAL='Released only digitally, when comic shops were closed or the print run was cancelled; first printed in the collected edition.'
ISSUE_NOTES={
 TTA:"Added: Comic Book Treasury's list gives this name to the Lazarus Contract Special.",
 'Supergirl #41':DIGITAL, 'Supergirl #42':DIGITAL,
 'The Terrifics #28':DIGITAL, 'The Terrifics #29':DIGITAL, 'The Terrifics #30':DIGITAL,
 'Detective Comics: 80th Anniversary Giant #1':'Sold only at Walmart, from mid-March 2019.',
 'Justice League 100-Page Giant #1':'Sold only at Walmart.',
 'Justice League 100-Page Giant #2':'Sold only at Walmart; out in the first week of August 2018.',
}
SOUTHLAND='#4–6 were never sold as single issues: DC cancelled them, and they were first printed in Vigilante: Southland (January 31, 2018).'
ISSUE_NOTES['Vigilante: Southland #4']=SOUTHLAND
HEADER=['# DC Rebirth',
 "> DC Rebirth in the order DC released it, week by week, from DC Universe: Rebirth #1 on May 25, 2016 to the end of Dark Nights: Death Metal in January 2021. Each line is one week of new comics, with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect, and DC Comics News's weekly lists for July 2019 to July 2020), with DC's own listings for the few weeks missing from both. Issues out the same week are in Comic Book Treasury's reading order.",
 "> The issues are Comic Book Treasury's complete DC Rebirth guide (https://www.comicbooktreasury.com/dc-rebirth-complete-reading-order/), with the series it skipped added. Crossovers were checked against Comic Book Herald's issue order.",
 "> Series are the 2016–2021 runs unless a year is given. Where two runs share a name, the year is given, e.g. Justice League (2018). Search DC Universe Infinite for the series name and pick that run, e.g. Batman (2016-).",
 "> Stand-alone stories outside continuity, such as DC Black Label books, and Injustice 2 are at the end as books. They don't affect the main story, so they can be read at any time or skipped.",
 "> Left out, as they have nothing to do with the DC Universe: the Sandman Universe line (The Dreaming, House of Whispers, Lucifer and Books of Magic; its John Constantine: Hellblazer is at the end as a book), the Hanna-Barbera books (The Flintstones and Exit, Stage Left!: The Snagglepuss Chronicles) and The Last God.",
 "> Previously: The New 52. Next: Infinite Frontier.",
]
MONTH_NOTES={
 '2016-04':['This special came out two months before Rebirth began. It leads into the Harley Quinn and Suicide Squad books below.'],
 '2016-05':['DC Universe: Rebirth #1 came out on May 25, 2016. Most series restart with a "Rebirth" one-shot, and many come out twice a month.'],
 '2016-06':['The last New 52 issues come out alongside these. They are in the New 52 list.'],
 '2017-11':['Doomsday Clock #1 came out on November 22, 2017. Its 12 issues run, with long gaps, until December 2019.'],
 '2018-04':['Action Comics #1000 came out on April 18, 2018.'],
 '2018-06':['"New Justice": new Justice League series start after No Justice.'],
 '2019-03':['Detective Comics #1000 came out on March 27, 2019.'],
 '2020-03':["Comic shops close for COVID at the end of the month. DC's new comics stop until May."],
 '2020-05':['New comics come back, now on Tuesdays through new distributors. A few issues from these months came out only digitally.'],
 '2021-01':['Future State (January and February 2021) and Infinite Frontier (from March) are in the Infinite Frontier list. The issues below finish stories from this one.'],
 '2024-02':['Red Hood: The Hill continues the story of Red Hood #51–52 from 2020, by the same writer. It came out years later, during Dawn of DC.'],
}
def events(x):
    ser,num,span,item_span=x.ser,x.num,x.span,x.item_span
    return [
 ('The Night of the Monster Men (Batman titles)',)+item_span('Batman: Night of the Monster Men'),
 ('Justice League vs. Suicide Squad',)+item_span('Justice League vs. Suicide Squad'),
 ('Superman Reborn (Superman titles)',)+item_span('Superman Reborn'),
 ('The Button (Batman, The Flash)',)+item_span('Batman/The Flash: The Button'),
 ('The Lazarus Contract (Titans, Teen Titans, Deathstroke)',)+span(lambda i:i in ('Titans #11','Teen Titans (2016) #8','Deathstroke #19','Deathstroke #20','Teen Titans (2016) Annual #1')),
 ('Dark Nights: Metal, with its Dark Days lead-ins and tie-ins',)+item_span('Dark Nights: Metal'),
 ('Super Sons of Tomorrow (Superman, Super Sons, Teen Titans)',)+item_span('Superman: Super Sons of Tomorrow'),
 ('Doomsday Clock',)+span(lambda i:ser(i)=='Doomsday Clock'),
 ('The Man of Steel, weekly',)+span(lambda i:ser(i)=='The Man of Steel'),
 ('No Justice, weekly',)+span(lambda i:ser(i)=='Justice League: No Justice'),
 ('Heroes in Crisis',)+span(lambda i:ser(i)=='Heroes in Crisis'),
 ('Drowned Earth (Justice League, Aquaman, Titans)',)+item_span('Justice League/Aquaman: Drowned Earth'),
 ('The Witching Hour (Wonder Woman, Justice League Dark)',)+item_span('Wonder Woman & the Justice League Dark: The Witching Hour'),
 ('Year of the Villain',)+span(lambda i:ser(i) in ("DC's Year of the Villain Special","Year of the Villain: Hell Arisen")),
 ('Event Leviathan',)+span(lambda i:ser(i)=='Event Leviathan'),
 ('City of Bane (Batman #75–85)',)+span(lambda i:ser(i)=='Batman' and 75<=num(i)<=85),
 ('The Joker War (Batman titles)',)+item_span('The Joker War'),
 ('Dark Nights: Death Metal',)+item_span('Dark Nights: Death Metal'),
 ('Endless Winter (Justice League titles)',)+item_span('Justice League: Endless Winter'),
]
TAIL=[
 ('Outside Continuity',"Stand-alone stories from the same years: every DC Black Label book about DC characters (the label began in 2018), and other books outside continuity that won or were nominated for awards, made best-of-the-year lists or were very well reviewed. Each is one book, listed in the order it started coming out. The badge on each book is its critic score out of 10: the average of its issues' critic scores on Comic Book Roundup.",
  lambda it: it['section'][0]!='Injustice 2', True),
 ('Injustice 2',"The alternate timeline of Injustice: Gods Among Us, in the New 52 list, carried on after the video game Injustice 2. Read it after that. The badges are critic scores, as above.",
  lambda it: it['section'][0]=='Injustice 2', False),
]
