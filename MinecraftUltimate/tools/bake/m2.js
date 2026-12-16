// M2 bake: entity check scenes. Places models at fixed spots/poses in Chromium, renders references,
// and writes the resolved scene spec for the native renderer. usage: node m2.js <page.html> <part> <assetsOut> <refOut>
const fs = require('fs'), path = require('path'), png = require('./png'), P = require('./page');
(async () => {
  const [page, part, outDir, refDir] = process.argv.slice(2);
  fs.mkdirSync(refDir, { recursive: true });
  const { browser, page: p } = await P.open(page);
  const sh = await p.evaluate(() => { const c = __bake.get('shadowTex').image; return { w: c.width, h: c.height, d: Array.from(c.getContext('2d').getImageData(0, 0, c.width, c.height).data) }; });
  fs.writeFileSync(path.join(outDir, 'shadow.png'), png(sh.w, sh.h, Buffer.from(sh.d)));
  const ents = [
    { t: 'bot', x: 46, z: 47, yaw: 0.6, held: ['pickaxe', 2], mode: 'work', phase: .7, clock: 1.3 },
    { t: 'zombie', kind: '', x: 49, z: 49, yaw: -2.4, mode: 'zombie', phase: 1.1 },
    { t: 'zombie', kind: 'villager', x: 43, z: 50, yaw: 1.2, mode: '', phase: 2 },
    { t: 'zombie', kind: 'ender', x: 51, z: 53, yaw: 3.0, mode: '', phase: 0 },
    { t: 'zombie', kind: '', boss: true, x: 40, z: 56, yaw: .3, mode: 'zombie', phase: .4 },
    { t: 'pig', kind: 'pig', x: 47, z: 53, yaw: .9 },
    { t: 'pig', kind: 'cow', x: 44, z: 54, yaw: -1.0 },
    { t: 'pig', kind: 'sheep', x: 50, z: 45, yaw: 2.2 },
  ];
  const views = [
    { name: 'ents', t: 0, p: [46, 0, 40], l: [46, 0, 51], fov: 70 },
    { name: 'ents_dusk', t: 0, p: [38, 0, 47], l: [48, 0, 51], fov: 60, tt: 'dusk' },
    { name: 'ents_night', t: 0, p: [55, 0, 44], l: [46, 0, 52], fov: 70, tt: 'night', torch: true },
  ];
  const meta = JSON.parse(fs.readFileSync(path.join(outDir, part + '.meta.json')));
  const pick = ph => meta.tkeys.reduce((a, k) => Math.abs(((k[1] % 1) + 1) % 1 - ph) < Math.abs(((a[1] % 1) + 1) % 1 - ph) ? k : a)[0];
  for (const v of views) { if (v.tt === 'dusk') v.t = pick(.48); if (v.tt === 'night') v.t = pick(.75); }
  const res = await p.evaluate(a => __bake.run(`(function(ents,views){
    var gy=function(x,z){return groundY(x,z)};
    var made=[];
    ents.forEach(function(e){
      var ent;
      if(e.t==='bot'){ent=bot.ent;}
      else if(e.t==='zombie'){ent=new Zombie(e.x,e.z,!!e.boss,e.kind).ent;}
      else {ent=new Pig(e.x,e.z,e.kind).ent;}
      e.y=gy(e.x,e.z);
      ent.root.position.set(e.x+.5,e.y,e.z+.5);ent.root.rotation.y=e.yaw;
      if(e.held)setHeld(ent,e.held[0],e.held[1]);
      if(e.t!=='pig'){ent.phase=e.phase;simClock=e.clock||0;animHumanoid(ent,0,true,0,e.mode);}
      if(ent.shadow)placeShadow(ent.shadow,e.x+.5,e.y+.5,e.z+.5);
      made.push(ent);
    });
    var keepRoots=new Set(made.map(function(m){return m.root}));var keepSh=new Set(made.map(function(m){return m.shadow}));
    var out=[];
    views.forEach(function(v){
      v.p[1]=gy(v.p[0],v.p[2])+2.2;v.l[1]=gy(v.l[0],v.l[2])+1;
      renderer.setPixelRatio(1);renderer.setSize(960,540,false);
      camera.aspect=960/540;camera.fov=v.fov;camera.updateProjectionMatrix();
      camera.position.fromArray(v.p);camera.lookAt(new THREE.Vector3().fromArray(v.l));camera.updateMatrixWorld();
      rebuildDirty(9999);lamps.length=0;
      if(v.torch)setTorch(v.p[0],v.p[1],v.p[2],12);else setTorch(0,0,0,0);
      applyEnv(v.t,camera,1);
      U.uTime.value=0;U.uSunD.value.copy(SKYU.uSunDir.value);
      var keep=new Set([blockMat,waterMat,sky.material,cloudMat,sunS.material,moonS.material,starsM]);
      scene.children.forEach(function(o){if(keepRoots.has(o)||keepSh.has(o)){o.visible=true;return;}
        if((o.isMesh||o.isPoints||o.isSprite||o.isLine||o.isGroup||o.isObject3D)&&!(o.material&&keep.has(o.material))&&!o.isCamera&&!o.isLight)o.visible=false;});
      debris.mesh.visible=sparks.mesh.visible=false;
      renderer.render(scene,camera);
      out.push(renderer.domElement.toDataURL('image/png'));
    });
    return {ents:ents,views:views,img:out};
  })(${JSON.stringify(a.ents)},${JSON.stringify(a.views)})`), { ents, views });
  res.views.forEach((v, i) => fs.writeFileSync(path.join(refDir, v.name + '.png'), Buffer.from(res.img[i].split(',')[1], 'base64')));
  fs.writeFileSync(path.join(outDir, part + '.m2scene.json'), JSON.stringify({ ents: res.ents, views: res.views }));
  await browser.close(); console.log('m2 bake ok');
})().catch(e => { console.error(e); process.exit(1); });
