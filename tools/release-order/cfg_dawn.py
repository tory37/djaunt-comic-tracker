SRC='../../app/src/test/resources/lists-0.1.34/dawn-of-dc.txt'   # the last version in Comic Book Treasury's order
ID='dawn-of-dc'
DATES='dd_dates.tsv'; OUT='dawn-of-dc.txt'; RULES='dd_rules.json'
def outside(it): return any('utside continuity' in n for n in it['notes'])
ISSUE_NOTES={
 'Dawn of DC Primer #1':'Free in comic shops.',
 'Dawn of DC: Knight Terrors FCBD Special Edition #1':'Free Comic Book Day 2023.',
 'Absolute Power FCBD Special Edition #1':'Free Comic Book Day 2024.',
}
HEADER=['# Dawn of DC',
 "> Dawn of DC in the order DC released it, week by week, from the stories leading into it in late 2022 to Absolute Power in 2024. Each line is one week of new comics, with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect, and Comic Book Roundup), with DC's own dates for free comics. Issues out the same week are in Comic Book Treasury's reading order.",
 "> The issues are Comic Book Treasury's Dawn of DC guide (https://www.comicbooktreasury.com/dawn-of-dc-reading-order/), with gaps filled. Crossovers follow its issue-by-issue guides for each event.",
 "> Batman, Detective Comics, Action Comics, Nightwing, Catwoman, Harley Quinn, Poison Ivy and Batman/Superman: World's Finest carry on from Infinite Frontier. Superman, Wonder Woman, The Flash, Green Lantern, Green Arrow, Shazam!, Titans, Blue Beetle, Birds of Prey and Batman and Robin are new runs that started in 2023.",
 "> Stand-alone stories outside continuity, such as DC Black Label books, are at the end as books. They don't affect the main story, so they can be read at any time or skipped.",
 "> Left out, as it has nothing to do with the DC Universe: The Nice House by the Sea, a DC Black Label horror story with no DC characters.",
 "> Previously: Infinite Frontier. Next: DC All In.",
]
MONTH_NOTES={
 '2021-05':['This special came out in 2021. Stargirl: The Lost Children, from November 2022, carries on its story.'],
 '2022-09':['The first weeks lead into Dawn of DC. They came out alongside the end of the Infinite Frontier list.'],
 '2023-01':['Dawn of DC begins, with new runs starting through the spring.'],
 '2024-10':['DC All In begins with DC All In Special #1 on October 2, 2024. It has its own list.'],
 '2025-01':['These Action Comics issues came out during DC All In, but are set before Absolute Power.'],
}
def events(x):
    ser,num,span,item_span=x.ser,x.num,x.span,x.item_span
    return [
 ('Knight Terrors',)+span(lambda i:ser(i).startswith('Knight Terrors')),
 ('Gotham War (Batman, Catwoman)',)+item_span('Batman/Catwoman: The Gotham War'),
 ('Beast World (Titans)',)+item_span('Titans: Beast World'),
 ('House of Brainiac (Superman titles)',)+item_span('Superman: House of Brainiac'),
 ('Absolute Power',)+span(lambda i:ser(i).startswith('Absolute Power') and 'FCBD' not in i),
]
TAIL=[
 ('Outside Continuity',"Stand-alone stories from the same years: every DC Black Label book about DC characters and, from 2024, every DC Elseworlds book, and other books outside continuity that won or were nominated for awards, made best-of-the-year lists or were very well reviewed. Each is one book, listed in the order it started coming out. The badge on each book is its critic score out of 10: the average of its issues' critic scores on Comic Book Roundup.",
  lambda it: True, True),
]
