// Bakes the time-resolved overlay data of an episode (narration lines after resolve/fit, cards, banners,
// crafting panels, objectives, chapters) for the native player. usage: node ui.js <page.html> <out.json>
const fs = require('fs'), P = require('./page');
(async () => {
  const [page, out] = process.argv.slice(2);
  const { browser, page: p } = await P.open(page);
  const ce = (fs.readFileSync(page, 'utf8').match(/var cine=([^;]+);/) || [0, 'false'])[1];
  const r = await p.evaluate((c) => __bake.run(c), `(function(){
    var cf=function(t){return ${ce};},iv=[],on=false,a=0;
    for(var t=0;t<=TL.end+1;t+=.25){var c=!!cf(t);if(c&&!on){a=t;on=true;}if(!c&&on){iv.push([a,t]);on=false;}}if(on)iv.push([a,1e9]);
    var g=function(n){try{return eval(n)}catch(e){return null}};
    return {lines:LINES.map(function(l){return {t:l.t,dur:l.dur,text:l.text}}),cards:g('CARDS'),banners:g('BANNERS'),crafts:g('CRAFTS'),objs:g('OBJS'),
      chapters:g('typeof CHAPTERS!=="undefined"?CHAPTERS:null'),end:TL.end,cine:iv,boss:TL.boss,craftD:TL.craftD};})()`);
  fs.writeFileSync(out, JSON.stringify(r)); await browser.close(); console.log(r.lines.length, 'lines');
})().catch(e => { console.error(e); process.exit(1); });
