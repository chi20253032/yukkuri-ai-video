// Records the engine state every 5 s of a FAST run (same path as seeking) for comparison with the native port.
// usage: node trace.js <page.html> <out.json>
const fs = require('fs'), P = require('./page');
(async () => {
  const [page, out] = process.argv.slice(2);
  const { browser, page: p } = await P.open(page);
  const code = `(function(){
    var o=[];resetSim();FAST=true;var next=${process.env.FROM||0};
    while(simT<${process.env.TO||'TL.end'}){simStep(STEP);
      if(simT>=next){next+=${process.env.STEP||5};updateCamera(0,simT,true);
        o.push({t:+simT.toFixed(3),bx:bot.b.x,by:bot.b.y,bz:bot.b.z,yaw:bot.yaw,mobs:mobs.length,cx:camera.position.x,cy:camera.position.y,cz:camera.position.z,fov:camera.fov,key:camKey,mined:stats.mined,placed:stats.placed,hp:bot.hp,fb:fireballs?fireballs.length:0,my:mobs.map(function(m){return +m.b.y.toFixed(3)}).join(',')});}}
    FAST=false;return o;})()`;
  const r = await p.evaluate((c) => __bake.run(c), code);
  fs.writeFileSync(out, JSON.stringify(r)); await browser.close();
})();
