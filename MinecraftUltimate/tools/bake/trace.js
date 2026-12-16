// Records the engine state every 5 s of a FAST run (same path as seeking) for comparison with the native port.
// usage: node trace.js <page.html> <out.json>
const fs = require('fs'), P = require('./page');
(async () => {
  const [page, out] = process.argv.slice(2);
  const { browser, page: p } = await P.open(page);
  const r = await p.evaluate(() => __bake.run(`(function(){
    var o=[];resetSim();FAST=true;var next=0;
    while(simT<TL.end){simStep(STEP);
      if(simT>=next){next+=5;updateCamera(0,simT,true);
        o.push({t:+simT.toFixed(3),bx:bot.b.x,by:bot.b.y,bz:bot.b.z,yaw:bot.yaw,mobs:mobs.length,cx:camera.position.x,cy:camera.position.y,cz:camera.position.z,fov:camera.fov,key:camKey,mined:stats.mined,placed:stats.placed});}}
    FAST=false;return o;})()`));
  fs.writeFileSync(out, JSON.stringify(r)); await browser.close();
})();
