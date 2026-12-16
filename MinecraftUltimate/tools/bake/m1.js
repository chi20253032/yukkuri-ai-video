// M1 bake: sun sprite texture, per-part environment metadata, and Chromium reference renders of the
// world (no entities) from fixed views, used to check the native renderer pixel by pixel.
// usage: node m1.js <page.html> <part> <assetsOut> <refOut>
const fs = require('fs'), path = require('path'), png = require('./png'), P = require('./page');
(async () => {
  const [page, part, outDir, refDir] = process.argv.slice(2);
  fs.mkdirSync(refDir, { recursive: true });
  const { browser, page: p } = await P.open(page);
  const sun = await p.evaluate(() => { const c = __bake.get('sunTex').image; return { w: c.width, h: c.height, d: Array.from(c.getContext('2d').getImageData(0, 0, c.width, c.height).data) }; });
  fs.writeFileSync(path.join(outDir, 'sun.png'), png(sun.w, sun.h, Buffer.from(sun.d)));
  const moon = await p.evaluate(() => { const c = __bake.get('moonTex').image; return { w: c.width, h: c.height, d: Array.from(c.getContext('2d').getImageData(0, 0, c.width, c.height).data) }; });
  fs.writeFileSync(path.join(outDir, 'moon.png'), png(moon.w, moon.h, Buffer.from(moon.d)));
  const meta = await p.evaluate(() => ({ tkeys: __bake.get('TKEYS'), end: __bake.get('TL').end, W: __bake.get('W'), D: __bake.get('D'), H: __bake.get('H') }));
  fs.writeFileSync(path.join(outDir, part + '.meta.json'), JSON.stringify(meta));
  const t0 = await p.evaluate(() => { __mc.ff(0); const c = __bake.get('camera'), L = __bake.get('cam').look; return { p: c.position.toArray(), l: L.toArray(), fov: c.fov }; });
  const views = [
    { name: 'start', t: 0, p: t0.p, l: t0.l, fov: t0.fov },
    { name: 'over', t: 0, p: [20, 60, 20], l: [64, 25, 64], fov: 70 },
    { name: 'low', t: 0, p: [70, 30, 30], l: [90, 24, 70], fov: 70 },
    { name: 'sunward', t: 0, p: [64, 40, 64], l: [0, 0, 0], fov: 70 },
    { name: 'dusk', t: meta.end * .55, p: [30, 45, 100], l: [80, 25, 50], fov: 70 },
    { name: 'late', t: meta.end, p: [100, 50, 100], l: [40, 20, 40], fov: 70 },
    { name: 'night', t: meta.tkeys.reduce((a, k) => Math.abs(((k[1] % 1) + 1) % 1 - .75) < Math.abs(((a[1] % 1) + 1) % 1 - .75) ? k : a)[0], p: [64, 45, 20], l: [64, 60, 120], fov: 70 },
    { name: 'nightdown', t: meta.tkeys.reduce((a, k) => Math.abs(((k[1] % 1) + 1) % 1 - .75) < Math.abs(((a[1] % 1) + 1) % 1 - .75) ? k : a)[0], p: [30, 50, 30], l: [70, 20, 70], fov: 70 },
  ];
  for (const v of views) {
    const url = await p.evaluate(v => {
      const B = __bake;
      return B.run(`(function(v){
        renderer.setPixelRatio(1);renderer.setSize(960,540,false);
        camera.aspect=960/540;camera.fov=v.fov;camera.updateProjectionMatrix();
        camera.position.fromArray(v.p);camera.lookAt(new THREE.Vector3().fromArray(v.l));camera.updateMatrixWorld();
        rebuildDirty(9999);lamps.length=0;setTorch(0,0,0,0);
        applyEnv(v.t,camera,1);
        U.uTime.value=0;U.uSunD.value.copy(SKYU.uSunDir.value);
        var keep=new Set([blockMat,waterMat,sky.material,cloudMat,sunS.material,moonS.material,starsM]);
        scene.traverse(function(o){if((o.isMesh||o.isPoints||o.isSprite||o.isLine)&&!keep.has(o.material))o.visible=false;});
        renderer.render(scene,camera);
        return renderer.domElement.toDataURL('image/png');
      })(${JSON.stringify(v)})`);
    }, v);
    fs.writeFileSync(path.join(refDir, v.name + '.png'), Buffer.from(url.split(',')[1], 'base64'));
  }
  fs.writeFileSync(path.join(outDir, part + '.m1views.json'), JSON.stringify(views));
  await browser.close();
  console.log('m1 bake ok', views.length);
})().catch(e => { console.error(e); process.exit(1); });
