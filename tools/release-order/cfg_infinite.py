SRC='../../app/src/test/resources/lists-0.1.32/infinite-frontier.txt'   # the last version in Comic Book Treasury's order
ID='infinite-frontier'
DATES='if_dates.tsv'; OUT='infinite-frontier.txt'; RULES='if_rules.json'
def outside(it): return any('utside continuity' in n for n in it['notes'])
# The source list has Peacekeeper-01 under two names, and a sixth Justice League Incarnate, which has five.
DUP={'Batman Secret Files: Peacekeeper #1':'Batman Secret Files: Peacekeeper-01 #1'}
DROP={'Justice League Incarnate #6'}
ISSUE_NOTES={
 'Justice League 2022 Annual #1':'Shops listed it as Justice League 2021 Annual #1.',
}
HEADER=['# Infinite Frontier',
 "> Infinite Frontier in the order DC released it, week by week, from Future State in January 2021 to Lazarus Planet in 2023. Each line is one week of new comics, with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect), with DC's own forecasts for the one week missing. Issues out the same week are in Comic Book Treasury's reading order.",
 "> The issues are Comic Book Treasury's complete Infinite Frontier guide (https://www.comicbooktreasury.com/infinite-frontier-reading-order/) and its Future State guide, with gaps filled. Crossovers follow Comic Book Herald's issue order where it gives one.",
 "> Batman, Detective Comics, Action Comics, Nightwing, Wonder Woman, The Flash, Catwoman, Justice League and Superman carry on from DC Rebirth, e.g. Batman (2016) and Superman (2018). Other series are the runs that started in 2021–2022, e.g. Harley Quinn (2021).",
 "> Stand-alone stories outside continuity, such as DC Black Label books, are at the end as books. They don't affect the main story, so they can be read at any time or skipped.",
 "> Left out, as it has nothing to do with the DC Universe: The Nice House on the Lake, a DC Black Label horror story with no DC characters.",
 "> Previously: DC Rebirth. Next: Dawn of DC.",
]
MONTH_NOTES={
 '2021-01':['Future State: two months of stories set in possible futures, between Dark Nights: Death Metal and the Infinite Frontier relaunch. Optional: the main story picks up again with Infinite Frontier #0 in March.'],
 '2021-03':['Infinite Frontier #0 starts the new era, and the new runs begin.'],
 '2023-01':['Dawn of DC begins this month, in its own list. Lazarus Planet and the issues below finish stories from this one.'],
}
def events(x):
    ser,num,span,item_span=x.ser,x.num,x.span,x.item_span
    return [
 ('Future State',)+span(lambda i:ser(i).startswith('Future State') and ser(i)!='Future State: Gotham'),
 ('Infinite Frontier',)+span(lambda i:ser(i)=='Infinite Frontier'),
 ('Batman: Fear State (Batman titles)',)+item_span('Batman: Fear State'),
 ('Trial of the Amazons (Wonder Woman titles)',)+item_span('Trial of the Amazons'),
 ('War for Earth-3 (Suicide Squad, Teen Titans Academy)',)+item_span('War for Earth-3'),
 ('Shadow War (Batman, Robin, Deathstroke Inc.)',)+item_span('Shadow War'),
 ('Dark Crisis on Infinite Earths',)+span(lambda i:ser(i).startswith('Dark Crisis')),
 ('Flashpoint Beyond',)+span(lambda i:ser(i)=='Flashpoint Beyond'),
 ('Superman: Kal-El Returns (Superman titles)',)+item_span('Superman: Kal-El Returns'),
 ('Lazarus Planet',)+item_span('Lazarus Planet'),
 ('Lazarus Planet: Revenge of the Gods',)+item_span('Lazarus Planet: Revenge of the Gods'),
]
TAIL=[
 ('Outside Continuity',"Stand-alone stories from the same years: every DC Black Label book about DC characters, and other books outside continuity that won or were nominated for awards, made best-of-the-year lists or were very well reviewed. Each is one book, listed in the order it started coming out. The badge on each book is its critic score out of 10: the average of its issues' critic scores on Comic Book Roundup.",
  lambda it: True, True),
]
