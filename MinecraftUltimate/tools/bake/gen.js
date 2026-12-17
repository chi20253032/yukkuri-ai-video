// Bakes the world-generation metadata a part's script uses (trees, ores, spawn points, layout constants).
// usage: node gen.js <page.html> <part> <assetsOut>
const fs = require('fs'), path = require('path'), P = require('./page');
(async () => {
  const [page, part, outDir] = process.argv.slice(2);
  const { browser, page: p } = await P.open(page);
  const names = ['TL', 'TREES', 'PIGSPAWN', 'MINE', 'DIAS', 'IRONS', 'COALS', 'SIDEORES', 'HOUSE', 'TOWER', 'PAD_Y', 'SEA', 'MT', 'SPAWN', 'W', 'D', 'H', 'NETHER', 'lampsBase', 'NZ', 'OBSIT', 'OBSPORTAL', 'END', 'SH', 'ARR', 'STAND', 'FR', 'FRAMEEYE_PRE', 'HOUSE_DECO', 'OUTER', 'FARM', 'PEN', 'STORE', 'PYR', 'VIL', 'ARENA', 'VHOUSES', 'FLA', 'FLB', 'FL2', 'FL3', 'OC', 'FM', 'MANS', 'DC', 'PAD', 'LS', 'RACE', 'ILG', 'HARD', 'A1', 'A2', 'A3', 'TKEYS'];
  const o = await p.evaluate(n => { const r = {}; n.forEach(k => { try { r[k] = JSON.parse(JSON.stringify(__bake.get(k))); } catch (e) { } }); return r; }, names);
  fs.writeFileSync(path.join(outDir, part + '.gen.json'), JSON.stringify(o));
  await browser.close(); console.log(Object.keys(o).join(' '));
})().catch(e => { console.error(e); process.exit(1); });
