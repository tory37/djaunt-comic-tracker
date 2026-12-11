"""Draws the app icon's layers as SVG: art/app-icon/{background,foreground,icon}.svg.

The design is a comic page in "shattered" diagonal panels (blue, red, orange gradients), the Djaunt
dragon glowing in the top panel and a check mark in the last, for a comic reading tracker. The
dragon is the brand mark from site/logo/djaunt-icon.svg (github.com/tory37/djaunt-branding), used
as is. Android crops an adaptive icon's layers to the middle two thirds and masks that to the
launcher's shape, so the foreground keeps to the middle (scaled to 72%).

Run: python3 art/app-icon/make.py && node art/app-icon/render.js
"""
import os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
src = open(os.path.join(ROOT, 'site', 'logo', 'djaunt-icon.svg')).read()
inner = src[src.index('<g>'):src.rindex('</svg>')]
DRAGON = f'<symbol id="dragon" viewBox="51.4 52.67 414.58 372.82" overflow="visible">{inner}</symbol>'


def lin(id_, a, b):
    return f'<linearGradient id="{id_}" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{a}"/><stop offset="1" stop-color="{b}"/></linearGradient>'


BACKGROUND = (
    lin('p1', '#0b3bff', '#7c4dff') + lin('p2', '#ff1f4b', '#8a0030') + lin('p3', '#ffb000', '#ff5a00'),
    '<rect width="512" height="512" fill="#f2f4ff"/>'
    '<polygon points="0,0 512,0 512,280 0,330" fill="url(#p1)"/>'
    '<polygon points="0,346 240,322 196,512 0,512" fill="url(#p2)"/>'
    '<polygon points="256,320 512,296 512,512 212,512" fill="url(#p3)"/>',
)


def dragon(cx, cy, w):
    h = w * 372.82 / 414.58
    x, y = cx - w / 2, cy - h / 2
    return (f'<use href="#dragon" x="{x}" y="{y}" width="{w}" height="{h}" fill="#00c8ff" '
            f'style="stroke:#00c8ff;stroke-width:18" filter="url(#glow)" opacity=".95"/>'
            f'<use href="#dragon" x="{x}" y="{y}" width="{w}" height="{h}" fill="#ffffff"/>')


FOREGROUND = (
    '<filter id="glow" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="6"/></filter>',
    '<g transform="translate(256 256) scale(0.72) translate(-256 -256)">'
    + dragon(256, 186, 250)
    + '<path d="M320,392 l30,30 l64,-74" fill="none" stroke="#fff" stroke-width="26" stroke-linecap="round" stroke-linejoin="round"/>'
    '</g>',
)


def svg(defs, body, extra=''):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"{extra}><defs>{DRAGON}{defs}</defs>{body}</svg>\n'


def write(name, text):
    with open(os.path.join(HERE, name), 'w') as f:
        f.write(text)


write('background.svg', svg(*BACKGROUND))
write('foreground.svg', svg(*FOREGROUND))
# The whole icon as a launcher would show it (the middle two thirds, rounded), for the website.
write('icon.svg', svg(BACKGROUND[0] + FOREGROUND[0] + '<clipPath id="r"><rect x="85" y="85" width="342" height="342" rx="76"/></clipPath>',
                      f'<g clip-path="url(#r)">{BACKGROUND[1]}{FOREGROUND[1]}</g>',
                      extra=' role="img" aria-label="Djaunt Comic Tracker"').replace('viewBox="0 0 512 512"', 'viewBox="85 85 342 342"'))
