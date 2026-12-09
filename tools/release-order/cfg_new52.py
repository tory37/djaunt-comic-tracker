SRC='../../app/src/test/resources/lists-0.1.28/new-52.txt'   # the last version in Comic Book Herald's order
ID='new-52'
DATES='n52_dates.tsv'; OUT='new-52.txt'; RULES='n52_rules.json'
DUP={'Justice League: Darkseid War #1':'Justice League: Darkseid War Special #1'}
def outside(it): return any('utside continuity' in n for n in it['notes']) or (it['section'] and it['section'][0].startswith('37.1) Injustice'))
ISSUE_NOTES={
 'The New 52! FCBD Special Edition #1':'Given away on Free Comic Book Day, May 5, 2012.',
 'The New 52: Futures End #0':'Given away on Free Comic Book Day, May 3, 2014.',
 'Superman/Wonder Woman #30':'Never sold as a single issue; first printed in Superman: Savage Dawn HC.',
 'Superman/Wonder Woman #31':'Never sold as a single issue; first printed in Superman: Savage Dawn HC.',
 'Batman/Superman Annual #3':'Never sold as a single issue; first printed in Batman/Superman Vol. 6 HC.',
}
HEADER=[ '# The New 52',
 "> The New 52 in the order DC released it, week by week, from Justice League #1 on August 31, 2011 to the last delayed issues in 2017. Each line is one week of new comics (they came out on Wednesdays), with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect), with DC's own listings for the few weeks missing from the archive. Issues out the same week are in Comic Book Herald's reading order.",
 "> The issues are Comic Book Herald's New 52 list (https://www.comicbookherald.com/reading-dc-comics/new-52-reading-order/), with the series it skipped added, checked against Comic Book Treasury, Storytelling DB, Crushing Krisis and Wikipedia.",
 "> Series are the 2011–2016 runs unless a year is given. Search DC Universe Infinite for the series name and pick that run, e.g. Batman (2011-2016). Where two runs in this era share a name, the year is given, e.g. Teen Titans (2014).",
 "> Stand-alone stories outside continuity, and the Injustice: Gods Among Us series, are at the end as books. They don't affect the main story, so they can be read at any time or skipped.",
 "> Left out, as it has nothing to do with the DC Universe: The Sandman: Overture, Neil Gaiman's prequel to The Sandman.",
 "> Previously: Flashpoint. Next: DC Rebirth.",
]
MONTH_NOTES={
 '2011-08':['The New 52 begins: Justice League #1 came out the same day as Flashpoint #5.'],
 '2011-09':['The other 51 new #1 issues come out this month, 12 or 13 a week.'],
 '2012-05':['The "Second Wave": six new series replace six cancelled ones.'],
 '2012-09':['The "Third Wave" of new series starts this month.'],
 '2015-06':['"DC You": a wave of new series and new directions for old ones, after Convergence.'],
 '2016-05':['DC Universe: Rebirth #1 came out on May 25, 2016. It starts the DC Rebirth list.'],
 '2016-06':['From here on, DC Rebirth series come out alongside the last New 52 issues below. They are in the DC Rebirth list.'],
}
def events(x):
    ser,num,span,item_span=x.ser,x.num,x.span,x.item_span
    return [
 ('The Night of the Owls (Batman titles)',)+item_span('Batman: The Night of the Owls'),
 ('The Culling (Teen Titans, Superboy, Legion Lost)',)+item_span('The Culling: Rise of the Ravagers'),
 ('Zero Month: a #0 origin issue for every series','2012-09','2012-09'),
 ('Rotworld (Animal Man, Swamp Thing)',)+item_span('Rotworld'),
 ('Rise of the Third Army (Green Lantern titles)',)+item_span('Green Lantern: Rise of the Third Army'),
 ('Death of the Family (Batman titles)',)+item_span('The Joker: Death of the Family'),
 ('Throne of Atlantis (Justice League, Aquaman)',)+span(lambda i:(ser(i)=='Justice League' and 15<=num(i)<=17) or (ser(i)=='Aquaman' and 15<=num(i)<=16)),
 ("H'el on Earth (Superman titles)",)+item_span("Superman: H'el on Earth"),
 ('Wrath of the First Lantern (Green Lantern titles)',)+item_span('Green Lantern: Wrath of the First Lantern'),
 ('Zero Year (Batman #21–33)',)+span(lambda i:ser(i)=='Batman' and 21<=num(i)<=33),
 ('Trinity War (Justice League titles)',)+item_span('Justice League: Trinity War'),
 ("Villains Month: issues taken over by villains, numbered like #23.1",'2013-09','2013-09'),
 ('Forever Evil',)+span(lambda i:ser(i)=='Forever Evil'),
 ('Forever Evil: Blight (Justice League Dark, Constantine, Pandora, Phantom Stranger)',)+item_span('Forever Evil: Blight'),
 ('Lights Out (Green Lantern titles)',)+item_span('Green Lantern: Lights Out'),
 ('Krypton Returns (Superman titles)',)+item_span('Superman: Krypton Returns'),
 ('Gothtopia (Batman titles)',)+item_span('Batman: Gothtopia'),
 ('Red Daughter of Krypton (Supergirl, Red Lanterns)',)+item_span('Red Daughter of Krypton'),
 ('Batman Eternal, weekly',)+span(lambda i:ser(i)=='Batman Eternal'),
 ('Superman: Doomed (Superman titles)',)+item_span('Superman: Doomed'),
 ('The New 52: Futures End, weekly',)+span(lambda i:ser(i)=='The New 52: Futures End'),
 ('Robin Rises (Batman and Robin)',)+item_span('Robin Rises'),
 ('The Multiversity',)+span(lambda i:ser(i).startswith('The Multiversity')),
 ('Futures End Month: issues set five years later, numbered Futures End #1','2014-09','2014-09'),
 ('Godhead (Green Lantern titles)',)+item_span('Green Lantern/New Gods: Godhead'),
 ('Endgame (Batman titles)',)+item_span('The Joker: Endgame'),
 ('Convergence, while the regular series pause for two months',)+span(lambda i:ser(i).startswith('Convergence')),
 ('The Darkseid War (Justice League)',)+span(lambda i:(ser(i)=='Justice League' and 40<=num(i)<=50) or ser(i).startswith('Justice League: Darkseid War')),
 ('Batman and Robin Eternal, weekly',)+span(lambda i:ser(i)=='Batman and Robin Eternal'),
 ('Robin War (Batman titles)',)+item_span('Robin War'),
 ('The Final Days of Superman (Superman titles)',)+item_span('Superman: The Final Days of Superman'),
]
TAIL=[
 ('Outside Continuity',"Stand-alone stories from the same years, picked because they won or were nominated for awards, made best-of-the-year lists or were very well reviewed. Each is one book, listed in the order it started coming out. (DC Black Label began in 2018 and the Elseworlds label was dormant.) The badge on each book is its critic score out of 10: the average of its issues' critic scores on Comic Book Roundup.",
  lambda it: not it['section'][0].startswith('37.1'), True),
 ('Injustice: Gods Among Us',"Set in the world of the Injustice video game, where Superman becomes a tyrant. Not part of the main story, but a big part of DC's output during the New 52. The badges are critic scores, as above.",
  lambda it: it['section'][0].startswith('37.1'), False),
]
