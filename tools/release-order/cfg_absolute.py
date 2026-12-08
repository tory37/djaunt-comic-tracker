SRC='../../app/src/test/resources/lists-0.1.34/absolute.txt'   # the last version in Comic Book Treasury's order
DATES='ab_dates.tsv'; OUT='absolute.txt'; RULES='ab_rules.json'
THROUGH='December 2, 2026'
def outside(it): return False
DROP={'Absolute Catwoman #5','Absolute Catwoman #6'}   # not out by THROUGH
# Out by THROUGH, but not yet placed by Comic Book Treasury: each goes after the issue before it.
EXTRA=[('Absolute Wonder Woman #23','Absolute Wonder Woman #22'),('Absolute Wonder Woman #24','Absolute Wonder Woman #23'),
 ('Absolute Wonder Woman #25','Absolute Wonder Woman #24'),('Absolute Wonder Woman #26','Absolute Wonder Woman #25'),
 ('Absolute Green Lantern #20','Absolute Green Lantern #19'),('Absolute Superman #26','Absolute Superman #25')]
EXTRA_DATES={'Absolute Wonder Woman #23':'2026-08-26','Absolute Wonder Woman #24':'2026-09-23','Absolute Wonder Woman #25':'2026-10-28',
 'Absolute Wonder Woman #26':'2026-11-25','Absolute Green Lantern #20':'2026-11-04','Absolute Superman #26':'2026-12-02'}
ISSUE_NOTES={
 'FCBD 2025: All In/Absolute Universe Special Edition #1':'Free Comic Book Day 2025. Read it for the "Mirror, Mirror" story, a teaser for the Absolute books that come next.',
 'Batman Day 2026: Batman of Two Worlds #1':'Read it for the short "Cut Short" story, set early in Batman\'s career.',
}
HEADER=['# Absolute Universe',
 "> The Absolute Universe in the order DC released it, week by week, from Absolute Batman #1 on October 9, 2024. Each line is one week of new comics, with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 "> The Absolute Universe is a separate world from the main DC Universe. It starts in DC All In Special #1, which is in the DC All In list. Read this list alongside DC All In, or on its own.",
 f"> The Absolute books are still coming out. This list has every week up to {THROUGH}; later weeks will come in app updates.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect, to February 2026, then Comic Book Roundup's weekly release pages). Issues out the same week are in Comic Book Treasury's reading order (https://www.comicbooktreasury.com/dc-absolute-universe-reading-order/).",
]
MONTH_NOTES={
 '2024-10':["Absolute Batman #1 starts the Absolute Universe, a week after DC All In Special #1."],
}
def events(x):
    ser,num,span,item_span=x.ser,x.num,x.span,x.item_span
    return [
 ("Wonder Woman meets Batman (Absolute Wonder Woman #15, Absolute Batman #16)",)+span(lambda i:i in ('Absolute Wonder Woman #15','Absolute Batman #16')),
]
TAIL=[]
