// Renders the icon layers drawn by make.py to the PNGs Android uses: each layer of an adaptive
// icon is 108dp square, at every screen density. Needs Playwright (Chromium).
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const here = __dirname;
const res = path.join(here, '..', '..', 'app', 'src', 'main', 'res');
const densities = { mdpi: 108, hdpi: 162, xhdpi: 216, xxhdpi: 324, xxxhdpi: 432 };

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  for (const layer of ['background', 'foreground']) {
    const svg = fs.readFileSync(path.join(here, `${layer}.svg`), 'utf8');
    for (const [dpi, px] of Object.entries(densities)) {
      await page.setViewportSize({ width: px, height: px });
      await page.setContent(`<html><body style="margin:0;background:transparent">${svg.replace('<svg ', `<svg width="${px}" height="${px}" `)}</body></html>`);
      const dir = path.join(res, `mipmap-${dpi}`);
      fs.mkdirSync(dir, { recursive: true });
      await page.screenshot({ path: path.join(dir, `ic_launcher_${layer}.png`), omitBackground: true, clip: { x: 0, y: 0, width: px, height: px } });
    }
  }
  await browser.close();
})();
