"""Builds the reading-order website from the app's built-in lists.

usage: python3 site/build.py [OUT]   (default docs; run from anywhere)

Every page comes from app/src/main/assets/lists/*.txt, the same text the app ships, so the site
and the app always hold the same lists. The built site is committed in docs/, which GitHub Pages
serves straight from the main branch (Settings > Pages: Deploy from a branch, main, /docs), so
publishing needs no Actions minutes. scripts/publish-release.sh rebuilds it with every release.
"""
import html, json, os, re, shutil, subprocess, sys, urllib.parse, datetime as D

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, 'tools', 'release-order'))
from listlib import parse_line  # same issue-note rules as the app's IssueNotes

LISTS = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'lists')
SITE = os.path.dirname(os.path.abspath(__file__))
REPO = 'tory37/djaunt-comic-tracker'
BASE = os.environ.get('SITE_BASE') or f'https://{REPO.split("/")[0]}.github.io/{REPO.split("/")[1]}/'
APK = f'https://github.com/{REPO}/releases/latest/download/comic-tracker.apk'
APP = 'Djaunt Comic Tracker'

# The lists in reading order, each with its page name (the words people search for) and a short blurb.
ERAS = [
    ('flashpoint', 'flashpoint-reading-order', 'Flashpoint', '2010–2011',
     'The lead-in books, then every issue of the 2011 event week by week.'),
    ('new-52', 'new-52-reading-order', 'The New 52', '2011–2016',
     'Every New 52 issue in release order, plus stand-alone books and Injustice.'),
    ('dc-rebirth', 'dc-rebirth-reading-order', 'DC Rebirth', '2016–2021',
     'From DC Universe: Rebirth #1 to Dark Nights: Death Metal, week by week.'),
    ('infinite-frontier', 'infinite-frontier-reading-order', 'Infinite Frontier', '2021–2023',
     'Future State through Lazarus Planet, in the order DC released it.'),
    ('dawn-of-dc', 'dawn-of-dc-reading-order', 'Dawn of DC', '2023–2024',
     'From the late-2022 lead-ins to Absolute Power, week by week.'),
    ('all-in', 'dc-all-in-reading-order', 'DC All In', '2024–now',
     'DC All In, DC K.O. and the Next Level, updated as new weeks come out.'),
    ('absolute', 'absolute-universe-reading-order', 'Absolute Universe', '2024–now',
     'Absolute Batman, Superman, Wonder Woman and the rest, week by week.'),
]
# Each era's accent colour: the stripe on its card, page header and weeks.
ERA_COLORS = {'flashpoint': '#f5b700', 'new-52': '#e4002b', 'dc-rebirth': '#0476f2', 'infinite-frontier': '#7c4dff',
              'dawn-of-dc': '#ff7a00', 'all-in': '#00b3a4', 'absolute': '#d4007a'}
OUTSIDE = ('Outside Continuity', 'Injustice: Gods Among Us', 'Injustice 2')
SCORE = re.compile(r'^Critic score:\s*(\d{1,2}(?:\.\d+)?)\s*/\s*10\b(?:.*?\bfrom\s+(\d+)\s+review)?', re.I)
WEEK = re.compile(r'^Week of (\w+ \d{1,2}, \d{4})$')
URL = re.compile(r'(https?://[^\s)]+[^\s).,;])')
RANGE = re.compile(r'^(.*#)\s*(\d+)\s*(?:-|–|—|to)\s*#?(\d+)$')

esc = lambda s: html.escape(s, quote=True)


# ---------- parsing: the app's list format (see ListFormat.kt) ----------

def parse(text):
    """{'title','notes','entries'}; entries are ('h', level, text, notes) / ('i', title, notes) / ('g', label, notes, items)."""
    title, notes, entries = None, [], []
    target = notes; group = None
    for raw in text.splitlines():
        line = raw.rstrip(); t = line.strip()
        if not t or t.startswith('//'): continue
        if t.startswith('>'):
            n = t[1:].strip()
            if n: target.append(n)
            continue
        m = re.match(r'^(#{1,6})\s+(.+)$', t)
        if m:
            group = None
            if len(m.group(1)) == 1 and title is None and not entries:
                title = m.group(2).strip(); target = notes
            else:
                h = ['h', max(2, len(m.group(1))), m.group(2).strip(), []]; entries.append(h); target = h[3]
            continue
        if line[0].isspace() and group is not None:
            for x in expand(t):
                it = ['i', x, []]; group[3].append(it); target = it[2]
            continue
        if len(t) > 1 and t.endswith(':'):
            group = ['g', t[:-1].strip(), [], []]; entries.append(group); target = group[2]; continue
        group = None
        for x in expand(re.sub(r'^[-*•]\s+', '', t)):
            it = ['i', x, []]; entries.append(it); target = it[2]
    return {'title': title or 'Untitled', 'notes': notes, 'entries': entries}


def expand(t):
    m = RANGE.match(t)
    if not m: return [t]
    a, b = int(m.group(2)), int(m.group(3))
    return [f'{m.group(1)}{n}' for n in range(a, b + 1)] if a < b <= a + 500 else [t]


# ---------- rendering ----------

def linkify(s):
    out, last = [], 0
    for m in URL.finditer(s):
        out.append(esc(s[last:m.start()]))
        u = m.group(1)
        out.append(f'<a href="{esc(u)}" rel="noopener">{esc(re.sub(r"^https?://(www\\.)?", "", u).rstrip("/"))}</a>')
        last = m.end()
    out.append(esc(s[last:]))
    return ''.join(out)


def dcui(issue):
    return 'https://www.dcuniverseinfinite.com/search?q=' + esc(urllib.parse.quote_plus(issue))


def score_html(notes):
    for n in notes:
        m = SCORE.match(n)
        if m:
            v = float(m.group(1)); cls = 'great' if v >= 8 else 'fine' if v >= 6 else 'poor'
            rev = f' from {m.group(2)} reviews' if m.group(2) else ''
            return (f'<span class="score {cls}" title="Critic score {v:.1f} out of 10{rev}">'
                    f'{v:.1f}<span class="sr"> out of 10{rev}</span></span>')
    return ''


def sources_html(text):
    """The app's sources.txt as HTML: "## " headings, "- " bullet lists and paragraphs."""
    out, bullets = [], []
    def flush():
        if bullets: out.append('<ul>' + ''.join(f'<li>{linkify(b)}</li>' for b in bullets) + '</ul>'); bullets.clear()
    for l in text.splitlines():
        l = l.strip()
        if l.startswith('- '): bullets.append(l[2:]); continue
        flush()
        if l.startswith('## '): out.append(f'<h2>{esc(l[3:])}</h2>')
        elif l: out.append(f'<p>{linkify(l)}</p>')
    flush()
    return '\n'.join(out)


def issues_html(issues):
    lis = ''.join(f'<li><a href="{dcui(i)}" rel="nofollow noopener" target="_blank">{esc(i)}</a></li>' for i in issues)
    return f'<ol class="issues">{lis}</ol>'


def notes_html(notes, skip_issue_notes=True):
    out = []
    for n in notes:
        if SCORE.match(n) or n.lower().startswith('critic score:'): continue
        if skip_issue_notes and parse_line(n): continue
        out.append(f'<p class="note">{linkify(n)}</p>')
    return ''.join(out)


def item_html(title, notes, cls=''):
    issues = []
    for n in notes:
        for x in parse_line(n) or []:
            if x not in issues: issues.append(x)
    m = WEEK.match(title)
    if m:
        d = D.datetime.strptime(m.group(1), '%B %d, %Y').date()
        head = (f'<h4 class="when"><time datetime="{d.isoformat()}">'
                f'<span class="wk">Week of</span> {esc(d.strftime("%B"))} {d.day}, {d.year}</time></h4>')
        return (f'<li class="card week"><div class="card-head">{head}'
                f'<span class="count">{len(issues)} issue{"s" if len(issues) != 1 else ""}</span></div>'
                f'{issues_html(issues)}{notes_html(notes)}</li>')
    badge = score_html(notes)
    reads = ''.join(f'<p class="reads">{esc(n)}</p>' for n in notes if parse_line(n))
    link = f'<a href="{dcui(title)}" rel="nofollow noopener" target="_blank">{esc(title)}</a>'
    return (f'<li class="card book{cls}"><div class="card-head"><h4 class="book-title">{link}</h4>{badge}</div>'
            f'{reads}{notes_html(notes)}</li>')


def slug(s):
    return re.sub(r'[^a-z0-9]+', '-', s.lower()).strip('-')


def stats(lst):
    weeks = [D.datetime.strptime(WEEK.match(e[1]).group(1), '%B %d, %Y').date()
             for e in walk(lst) if e[0] == 'i' and WEEK.match(e[1])]
    issues = set(); sec = ''
    for e in lst['entries']:
        if e[0] == 'h' and e[1] == 2: sec = e[2]
        if sec in OUTSIDE: continue
        for it in ([e] if e[0] == 'i' else e[3] if e[0] == 'g' else []):
            for n in it[2]: issues.update(parse_line(n) or [])
    books = sum(1 for sec, e in sections_items(lst) if sec in OUTSIDE)
    return {'weeks': len(weeks), 'issues': len(issues), 'first': min(weeks) if weeks else None,
            'last': max(weeks) if weeks else None, 'books': books}


def walk(lst):
    for e in lst['entries']:
        yield e
        if e[0] == 'g':
            yield from e[3]


def sections_items(lst):
    sec = ''
    for e in lst['entries']:
        if e[0] == 'h' and e[1] == 2: sec = e[2]
        if e[0] == 'i': yield sec, e


def body_html(lst):
    """The list's sections as collapsible panels, weeks and books as cards."""
    out = []; open_sec = False; open_list = False
    def close_list():
        nonlocal open_list
        if open_list: out.append('</ol>'); open_list = False
    def ensure_list(cls='cards'):
        nonlocal open_list
        if not open_list: out.append(f'<ol class="{cls}">'); open_list = True
    for e in lst['entries']:
        if e[0] == 'h' and e[1] == 2:
            close_list()
            if open_sec: out.append('</div></details></section>')
            sid = slug(e[2]); open_sec = True
            outside = ' outside' if e[2] in OUTSIDE else ''
            out.append(f'<section class="sec{outside}" id="{sid}"><details open><summary><h2>{esc(e[2])}</h2></summary>'
                       f'<div class="sec-body">{notes_html(e[3], False)}')
        elif e[0] == 'h':
            close_list()
            out.append(f'<h3 class="sub" id="{slug(e[2])}">{esc(e[2])}</h3>{notes_html(e[3], False)}')
        elif e[0] == 'g':
            close_list()
            items = ''.join(item_html(i[1], i[2]) for i in e[3])
            out.append(f'<div class="group"><h4 class="group-title">{esc(e[1])}</h4>{notes_html(e[2], False)}'
                       f'<ol class="cards">{items}</ol></div>')
        else:
            ensure_list(); out.append(item_html(e[1], e[2]))
    close_list()
    if open_sec: out.append('</div></details></section>')
    return ''.join(out)


def toc_html(lst):
    secs = [e[2] for e in lst['entries'] if e[0] == 'h' and e[1] == 2]
    if len(secs) < 2: return ''
    return '<nav class="toc" aria-label="Jump to">' + ''.join(
        f'<a href="#{slug(s)}">{esc(s)}</a>' for s in secs) + '</nav>'


def fmt(d):
    return f'{d.strftime("%B")} {d.day}, {d.year}'


def cta(small=False):
    return (f'<div class="cta{" small" if small else ""}">'
            f'<a class="btn" href="{APK}" rel="nofollow">Download the app to track</a>'
            f'<p class="cta-note">Free for Android. Tick off each week as you read it, pick up where you left off, and jump from issue to issue in the DC Universe Infinite app. '
            f'<a href="{BASE}#install">How to install</a></p></div>')


def logo(name, cls):
    """A Djaunt logo file from site/logo (copied as-is from the djaunt-branding repo), inline so CSS can colour it."""
    svg = open(os.path.join(SITE, 'logo', name + '.svg'), encoding='utf-8').read()
    svg = re.sub(r'<title>.*?</title>\s*', '', svg, flags=re.S)
    svg = re.sub(r' role="img" aria-label="[^"]*"', '', svg)
    return re.sub(r'\s+', ' ', svg.replace('<svg ', f'<svg class="{cls}" aria-hidden="true" focusable="false" ', 1)).strip()


def page(path, title, desc, body, jsonld, extra_head='', era=None):
    canon = BASE + path
    ld = ''.join(f'<script type="application/ld+json">{json.dumps(x, ensure_ascii=False)}</script>' for x in jsonld)
    return f'''<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{esc(title)}</title>
<meta name="description" content="{esc(desc)}">
<link rel="canonical" href="{canon}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="{APP}: DC Comics Reading Orders">
<meta property="og:title" content="{esc(title)}">
<meta property="og:description" content="{esc(desc)}">
<meta property="og:url" content="{canon}">
<meta property="og:image" content="{BASE}social.png">
<meta name="twitter:card" content="summary_large_image">
<meta name="theme-color" content="#0a1020">
<link rel="icon" href="{BASE}icon.svg" type="image/svg+xml">
<link rel="preload" href="{BASE}fonts/bebas_neue.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="{BASE}style.css">
{ld}{extra_head}
</head>
<body{f' style="--era:{era}"' if era else ''}>
<header class="top"><div class="wrap top-in">
<a class="brand" href="{BASE}">{logo('djaunt-icon', 'dragon')}<span class="names">{logo('djaunt-wordmark', 'wordmark')}<span><span class="sr">Djaunt </span>DC Reading Orders</span></span></a>
<a class="btn btn-top" href="{APK}" rel="nofollow">Get the app</a>
</div></header>
<main class="wrap">
{body}
</main>
<footer class="foot"><div class="wrap">
<p>The same lists as the free <a href="{BASE}#install">{APP}</a> Android app, built from
<a href="https://github.com/{REPO}">its open source</a>. Where the lists come from: <a href="{BASE}sources/">Sources</a>.</p>
<p>Not affiliated with DC. DC characters and titles are trademarks of DC Comics.</p>
</div></footer>
<script src="{BASE}site.js" defer></script>
</body>
</html>
'''


def verification():
    """Meta tags proving the site is ours to Google Search Console and Bing Webmaster Tools, from
    site/verification.json: {"google": "<content of its meta tag>", "bing": "<content>"}."""
    f = os.path.join(SITE, 'verification.json')
    if not os.path.exists(f): return ''
    names = {'google': 'google-site-verification', 'bing': 'msvalidate.01'}
    return ''.join(f'<meta name="{names[k]}" content="{esc(v)}">' for k, v in json.load(open(f)).items() if k in names and v)


def updated(file):
    """The day the list last changed: its last commit, or today if it has uncommitted changes."""
    try:
        if subprocess.run(['git', 'status', '--porcelain', '--', file], cwd=ROOT,
                          capture_output=True, text=True).stdout.strip():
            return D.date.today().isoformat()
        d = subprocess.run(['git', 'log', '-1', '--format=%cs', '--', file], cwd=ROOT,
                           capture_output=True, text=True).stdout.strip()
        if d: return d
    except OSError:
        pass
    return D.date.today().isoformat()


def build(out):
    if os.path.exists(out): shutil.rmtree(out)
    os.makedirs(out)
    for f in ('style.css', 'site.js', 'icon.svg', 'social.png'):
        if os.path.exists(os.path.join(SITE, f)): shutil.copy(os.path.join(SITE, f), out)
    shutil.copytree(os.path.join(SITE, 'fonts'), os.path.join(out, 'fonts'))
    eras, urls = [], []
    for i, (lid, path, name, years, blurb) in enumerate(ERAS):
        file = os.path.join(LISTS, lid + '.txt')
        lst = parse(open(file, encoding='utf-8').read())
        st = stats(lst); mod = updated(file)
        eras.append((lid, path, name, years, blurb, st))
        span = years.replace('now', 'today')
        title = f'{name} Reading Order: Every Issue in Release Order, Week by Week'
        if len(title) > 70: title = f'{name} Reading Order, Week by Week'
        era = name if lid == 'absolute' else f'the DC Universe of {name}'
        desc = (f'Read {era} ({span}) in the order DC released it: {st["weeks"]} weeks and {st["issues"]:,} issues.'
                + (f' Plus {st["books"]} stand-alone books with critic scores.' if st['books'] else '')
                + ' Free Android app to track your reading.')
        prev = ERAS[i - 1] if i else None; nxt = ERAS[i + 1] if i + 1 < len(ERAS) else None
        nav = '<nav class="era-nav">' + (
            f'<a class="prev" href="{BASE}{prev[1]}/">← {esc(prev[2])}</a>' if prev else '<span></span>') + (
            f'<a class="next" href="{BASE}{nxt[1]}/">{esc(nxt[2])} →</a>' if nxt else '<span></span>') + '</nav>'
        facts = [f'<li><b>{st["weeks"]}</b> weeks</li>', f'<li><b>{st["issues"]:,}</b> issues</li>']
        if st['books']: facts.append(f'<li><b>{st["books"]}</b> stand-alone books</li>')
        intro = ''.join(f'<p>{linkify(n)}</p>' for n in lst['notes'])
        body = f'''<nav class="crumbs" aria-label="Breadcrumb"><a href="{BASE}">DC reading orders</a> › <span>{esc(name)}</span></nav>
<div class="hero panel">
<h1>{esc(name)} Reading Order</h1>
<p class="lede">Every {esc(name) + ' comic' if lid == 'absolute' else 'DC Universe comic of ' + esc(name)} ({esc(span)}) in the order DC released it. Each card is one week of new comics, its issues in the order to read them. Tap an issue to find it on DC Universe Infinite.</p>
<ul class="facts">{''.join(facts)}</ul>
{cta()}
</div>
<details class="about panel"><summary>About this list</summary>{intro}<p>Where it comes from: <a href="{BASE}sources/">Sources</a>.</p><p class="updated">Updated <time datetime="{mod}">{mod}</time>.</p></details>
{toc_html(lst)}
<div class="filter"><label for="q">Find a comic</label><input id="q" type="search" placeholder="e.g. Batman #50" autocomplete="off"><span id="qn" aria-live="polite"></span></div>
{body_html(lst)}
{nav}
{cta(True)}'''
        crumbs = {'@context': 'https://schema.org', '@type': 'BreadcrumbList', 'itemListElement': [
            {'@type': 'ListItem', 'position': 1, 'name': 'DC reading orders', 'item': BASE},
            {'@type': 'ListItem', 'position': 2, 'name': f'{name} reading order', 'item': f'{BASE}{path}/'}]}
        article = {'@context': 'https://schema.org', '@type': 'Article', 'headline': f'{name} Reading Order',
                   'description': desc, 'dateModified': mod, 'url': f'{BASE}{path}/',
                   'author': {'@type': 'Organization', 'name': APP}, 'image': f'{BASE}social.png'}
        os.makedirs(os.path.join(out, path))
        open(os.path.join(out, path, 'index.html'), 'w', encoding='utf-8').write(
            page(path + '/', title, desc, body, [crumbs, article], era=ERA_COLORS[lid]))
        urls.append((f'{BASE}{path}/', mod))

    cards = ''.join(f'''<li class="era panel" style="--era:{ERA_COLORS[lid]}"><a href="{BASE}{path}/">
<span class="era-n">{n + 1}</span><h3>{esc(name)}</h3><p class="years">{years}</p><p>{esc(blurb)}</p>
<p class="era-facts">{st["weeks"]} weeks · {st["issues"]:,} issues{f" · {st['books']} books" if st['books'] else ""}</p></a></li>'''
                    for n, (lid, path, name, years, blurb, st) in enumerate(eras))
    total = sum(e[5]['issues'] for e in eras)
    desc = (f'Every DC Universe reading order from Flashpoint to DC All In and the Absolute Universe, in the order DC '
            f'released it, week by week: {total:,} issues. Free Android app to track your reading.')
    body = f'''<div class="hero panel home">
<h1>DC Comics reading order, week by week</h1>
<p class="lede">Read the DC Universe the way it came out. Every era from Flashpoint to today, one week of new comics at a time,
with crossovers already slotted in and the best stand-alone books scored by critics.</p>
<ul class="facts"><li><b>{len(eras)}</b> eras</li><li><b>{total:,}</b> issues</li><li><b>2011</b> to now</li></ul>
{cta()}
</div>
<h2 class="h2">Start anywhere, read in order</h2>
<ol class="eras">{cards}</ol>
<section class="panel why">
<h2>Why release order?</h2>
<p>A comic shop's week is the closest thing to the order DC meant: every series moving forward together, crossovers
landing when they're supposed to, and no guessing which issue of which book comes next. These lists put every issue
of each era in the week it came out, using the weekly shipping lists shops received, with issues out the same week
in a recommended reading order. The <a href="{BASE}sources/">Sources</a> page says where each part comes from.</p>
<p>Stand-alone DC Universe stories outside continuity, DC Black Label and Elseworlds books among them, sit at the end of
each era as books, each with a critic score out of 10 so you can pick the best.</p>
</section>
<section class="panel" id="read-on-dc">
<h2>Read straight through on DC Universe Infinite</h2>
<p>With a <a href="https://www.dcuniverseinfinite.com/" rel="nofollow noopener" target="_blank">DC Universe Infinite</a>
subscription, the app takes you from one issue to the next without searching. Tap Read on any issue and it opens
right in the DC app's reader.</p>
<div class="notif" aria-hidden="true"><div class="notif-app">{APP} · Up next</div>
<div class="notif-title">Flashpoint #2</div><div class="notif-text">Flashpoint · Week of June 1, 2011 · 1 of 5</div>
<div class="notif-actions"><span>Done, next</span><span>Open in DC</span></div></div>
<ol class="steps"><li>Tap Read on an issue. It opens in the DC app, and an <b>Up next</b> notification shows what you're on.</li>
<li>Finish the issue, pull down your notifications and tap <b>Done, next</b>.</li>
<li>The issue is ticked off and the next one in the list opens in the DC app: a whole week, then on to the next week.</li></ol>
<p>Prefer not to pull down your notifications? Turn on the side buttons: a small tab on the right edge of the screen goes
on to the next issue, one on the left goes back, and you can drag each up or down to where your thumb is. With usage
access turned on they only show while DC Universe Infinite is on screen. The app's Reading on DC page walks you through it.</p>
<p class="cta-note">The app finds each issue on DC's own search the first time you open it and remembers it, telling
same-named series apart by the week they came out. Anything it can't find falls back to a search with the name copied.</p>
</section>
<section class="panel" id="install">
<h2>Track it with the app</h2>
<p><b>{APP}</b> is a free Android app with these same lists. Tap a week to mark it read, see your progress per era,
year and event, jump to what's up next, and <a href="{BASE}#read-on-dc">read issue after issue on DC Universe Infinite</a>.
Lists update with the app.</p>
<ol class="steps"><li>Download <a href="{APK}" rel="nofollow">comic-tracker.apk</a> on your Android phone.</li>
<li>Open it and allow your browser to install apps if Android asks.</li>
<li>Later updates install over it and keep your progress.</li></ol>
{cta(True)}
</section>'''
    site = {'@context': 'https://schema.org', '@type': 'WebSite', 'name': 'Djaunt DC Reading Orders', 'url': BASE}
    app = {'@context': 'https://schema.org', '@type': 'MobileApplication', 'name': APP, 'operatingSystem': 'Android',
           'applicationCategory': 'LifestyleApplication', 'downloadUrl': APK, 'url': BASE + '#install',
           'offers': {'@type': 'Offer', 'price': '0', 'priceCurrency': 'USD'},
           'description': 'Track your progress through DC Comics reading orders, week by week.'}
    itemlist = {'@context': 'https://schema.org', '@type': 'ItemList', 'name': 'DC Comics reading orders',
                'itemListElement': [{'@type': 'ListItem', 'position': n + 1, 'name': f'{e[2]} reading order',
                                     'url': f'{BASE}{e[1]}/'} for n, e in enumerate(eras)]}
    src = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'sources.txt')
    os.makedirs(os.path.join(out, 'sources'))
    open(os.path.join(out, 'sources', 'index.html'), 'w', encoding='utf-8').write(
        page('sources/', 'Sources: How the DC Reading Orders Are Made',
             'Where the DC reading orders come from: release weeks from comic shops\' shipping lists, reading '
             'guides for which issues and their order, and critic scores.',
             f'''<nav class="crumbs" aria-label="Breadcrumb"><a href="{BASE}">DC reading orders</a> › <span>Sources</span></nav>
<div class="hero panel"><h1>Sources</h1></div>
<div class="panel sources">{sources_html(open(src, encoding='utf-8').read())}</div>''', []))
    urls.append((f'{BASE}sources/', updated(src)))
    home_mod = max(u[1] for u in urls)
    open(os.path.join(out, 'index.html'), 'w', encoding='utf-8').write(
        page('', 'DC Comics Reading Order, Week by Week: Flashpoint to DC All In', desc, body, [site, app, itemlist],
             verification()))
    urls.insert(0, (BASE, home_mod))
    sm = ''.join(f'<url><loc>{u}</loc><lastmod>{m}</lastmod></url>' for u, m in urls)
    open(os.path.join(out, 'sitemap.xml'), 'w').write(
        f'<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">{sm}</urlset>\n')
    open(os.path.join(out, 'robots.txt'), 'w').write(f'User-agent: *\nAllow: /\nSitemap: {BASE}sitemap.xml\n')
    open(os.path.join(out, '404.html'), 'w', encoding='utf-8').write(
        page('404.html', 'Page not found | DC Comics Reading Orders', 'Page not found.',
             f'<div class="hero panel"><h1>Page not found</h1><p class="lede"><a href="{BASE}">See every DC reading order</a>.</p></div>',
             [], '<meta name="robots" content="noindex">'))
    open(os.path.join(out, '.nojekyll'), 'w').close()
    for u, _ in urls: print(u)


if __name__ == '__main__':
    build(os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, 'docs')))
