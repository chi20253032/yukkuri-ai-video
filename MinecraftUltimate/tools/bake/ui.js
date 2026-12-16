// Bakes the time-resolved overlay data of an episode (narration lines after resolve/fit, cards, banners,
// crafting panels, objectives, chapters) for the native player. usage: node ui.js <page.html> <out.json>
const fs = require('fs'), P = require('./page');
(async () => {
  const [page, out] = process.argv.slice(2);
  const { browser, page: p } = await P.open(page);
  const r = await p.evaluate(() => __bake.run(`(function(){
    var g=function(n){try{return eval(n)}catch(e){return null}};
    return {lines:LINES.map(function(l){return {t:l.t,dur:l.dur,text:l.text}}),cards:g('CARDS'),banners:g('BANNERS'),crafts:g('CRAFTS'),objs:g('OBJS'),
      chapters:g('typeof CHAPTERS!=="undefined"?CHAPTERS:null'),end:TL.end,cine:[TL.houseEnd,TL.dawn,TL.tower,TL.bossEnd],boss:TL.boss,craftD:TL.craftD};})()`));
  fs.writeFileSync(out, JSON.stringify(r)); await browser.close(); console.log(r.lines.length, 'lines');
})().catch(e => { console.error(e); process.exit(1); });
