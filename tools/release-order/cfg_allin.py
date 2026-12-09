SRC='../../app/src/test/resources/lists-0.1.34/all-in.txt'   # the last version in Comic Book Treasury's and Comic Book Herald's order
DATES='ai_dates.tsv'; OUT='all-in.txt'; RULES='ai_rules.json'
from listlib import last_week
ID='all-in'; ONGOING=True   # still coming out: see ongoing.tsv
THROUGH=last_week()
# Black Label books the source list put among the main-line books
BLACK_LABEL={'Batman/Green Arrow/The Question: Arcadia'}
def outside(it): return any('utside continuity' in n for n in it['notes']) or it['title'] in BLACK_LABEL
# The Legion of Darkseid Special came out as the Omega Act Special, already listed in DC K.O.
DUP={'Justice League: Legion of Darkseid Special #1':'Justice League: The Omega Act Special #1'}
# A note the source list wrote like an issue. (Issues not out yet have no date, so they're left out.)
DROP={'Leads into Justice League Unlimited #23.'}
ISSUE_NOTES={
 'Justice League: The Omega Act Special #1':'Some lists call it Justice League: Legion of Darkseid Special #1.',
 'The Power Company: Josiah Power #1':'A one-shot from 2002, reprinted in DC Power: Rise of the Power Company: Josiah Power\'s origin.',
 'FCBD 2025: All In/Absolute Universe Special Edition #1':'Free Comic Book Day 2025.',
 'Clayface #1':'Its cover title is Clayface: Celebrity Dirt.',
 'Aquaman #15':'From #15 the series is called Emperor Aquaman.',
}
HEADER=['# DC All In',
 "> The DC All In era of the DC Universe in the order DC released it, week by week, from DC All In Special #1 on October 2, 2024 through the DC K.O. crossover and Act II, the Next Level. Each line is one week of new comics, with its issues in a note to read in order on DC Universe Infinite or anywhere else.",
 f"> DC All In is still coming out. This list has every week up to {THROUGH}; later weeks will come in app updates.",
 "> Release weeks are from comic shops' weekly shipping lists (ComicList, archived on GoCollect, to February 2026, then Comic Book Roundup's weekly release pages), with DC's own dates for a few specials. Issues out the same week are in the guides' reading order.",
 "> The issues are Comic Book Treasury's DC All In guide (https://www.comicbooktreasury.com/dc-all-in-reading-order/) and its DC K.O. guide for Act I, and Comic Book Herald's DC Next Level guide (https://www.comicbookherald.com/reading-dc-comics/dc-next-level-reading-order/) for Act II.",
 "> Superman, Action Comics, Wonder Woman, Detective Comics, Catwoman, Nightwing, Harley Quinn, Poison Ivy, Batman and Robin, Birds of Prey, Power Girl, Green Lantern, Green Arrow, The Flash, Titans, Shazam! and Batman/Superman: World's Finest carry on from Dawn of DC. Batman is the 2016 run until Batman (2025) #1 in September 2025.",
 "> Stand-alone DC Universe stories outside continuity, such as DC Black Label books, are at the end as books. They don't affect the main story, so they can be read at any time or skipped.",
 "> Previously: Dawn of DC. The Absolute Universe has its own list, read alongside this one.",
]
MONTH_NOTES={
 '2022-08':["This 2022 anthology's Black Lightning story leads into Black Lightning (2024), and is collected with it."],
 '2024-01':["DC Power 2024's Black Lightning story also leads into Black Lightning (2024)."],
 '2023-11':["This Supergirl special leads into Supergirl (2025), and is collected with it."],
 '2024-09':["These issues came out just before DC All In began."],
 '2024-10':["DC All In begins with DC All In Special #1 on October 2, 2024. Absolute Batman #1 starts the Absolute Universe a week later, in its own list."],
 '2025-09':["Batman (2025) #1 starts a new Batman run."],
}
def events(x):
    ser,num,span,item_span=x.ser,x.num,x.span,x.item_span
    return [
 ('We Are Yesterday (Justice League Unlimited, World\'s Finest)',)+item_span("Justice League Unlimited/World's Finest: We Are Yesterday"),
 ('The Starbreaker Supremacy (Green Lantern, Green Lantern Corps)',)+item_span('Green Lantern/Green Lantern Corps: The Starbreaker Supremacy'),
 ('DC K.O.',)+span(lambda i:ser(i).startswith('DC K.O.')),
 ('Superman: Kingdom of Zod (Superman titles)',)+item_span('Superman: Kingdom of Zod'),
 ('Batman: Bad Seeds (Batman titles)',)+span(lambda i:ser(i).startswith('Batman: Bad Seeds')),
 # still coming out, so no "Ending"
 ('First Light (Green Lantern, Green Lantern Corps)',item_span('Green Lantern/Green Lantern Corps: First Light')[0],'later'),
]
TAIL=[
 ('Outside Continuity',"Stand-alone DC Universe stories from the same years: DC Black Label and DC Elseworlds books, and other books outside continuity that won or were nominated for awards, made best-of-the-year lists or were very well reviewed. Each is one book, listed in the order it started coming out. The badge on each book is its critic score out of 10: the average of its issues' critic scores on Comic Book Roundup.",
  lambda it: True, True),
]
