// Bakes the block texture atlas by running the page's own makeAtlas() in Chromium (pixel-exact).
// usage: node atlas.js <page.html> <out.png>
const fs = require('fs'), X = require('./extract'), png = require('./png'), { chromium } = require('playwright');
(async () => {
  const [page, out] = process.argv.slice(2);
  const src = X.js(page);
  const names = ['mulberry', 'hash2', 'vnoise2', 'fbm2', 'makeAtlas']; if (src.indexOf('function atlasExtra(') >= 0) names.push('atlasExtra');
  const code = names.map(n => X.fn(src, n)).join('\n');
  const b = await chromium.launch(); const p = await b.newPage();
  const r = await p.evaluate(c => {
    window.THREE = { CanvasTexture: function (cv) { this.canvas = cv; }, NearestFilter: 0 };
    const t = new Function('var SEED=1337;var clamp=function(x,a,b){return x<a?a:(x>b?b:x)};var lerp=function(a,b,t){return a+(b-a)*t};' + c + ';return makeAtlas();')();
    const cv = t.canvas; return { w: cv.width, h: cv.height, d: Array.from(cv.getContext('2d').getImageData(0, 0, cv.width, cv.height).data) };
  }, code);
  await b.close();
  fs.writeFileSync(out, png(r.w, r.h, Buffer.from(r.d)));
  console.log('atlas', r.w + 'x' + r.h, '->', out);
})();
