// Bakes an episode's start-of-episode world (blocks + column tops) into a gzip binary for the native engine.
// Format: "MUW1", W,D,H (int32 LE), blocks[W*D*H] (u8, index x+W*(z+D*y)), topY[W*D] (int16 LE)
const fs = require('fs'), zlib = require('zlib'), P = require('./page');
(async () => {
  const [pageFile, out] = process.argv.slice(2);
  const { browser, page } = await P.open(pageFile);
  const r = await page.evaluate(() => {
    const B = window.__bake, b = B.get('baseBlocks'), t = B.get('baseTop');
    const dims = [];
    let db = null; try { db = B.get('dimBase'); } catch (e) { }
    if (db) for (let d = 1; d < db.length; d++) if (db[d]) dims.push({ d, b: Array.from(db[d]), t: Array.from(B.get('dimTopA')[d]) });
    const g = (n) => { try { return B.get(n); } catch (e) { return null; } };
    [[2, 'endBase', 'endTop'], [3, 'outerBase', 'outerTop']].forEach(([d, nb, nt]) => { if (!dims.some(x => x.d === d) && g(nb) && g(nt)) dims.push({ d, b: Array.from(g(nb)), t: Array.from(g(nt)) }); });
    return { W: B.get('W'), D: B.get('D'), H: B.get('H'), b: Array.from(b), t: Array.from(t), dims };
  });
  await browser.close();
  const head = Buffer.alloc(16); head.write('MUW1'); head.writeInt32LE(r.W, 4); head.writeInt32LE(r.D, 8); head.writeInt32LE(r.H, 12);
  const top = Buffer.alloc(r.t.length * 2); r.t.forEach((v, i) => top.writeInt16LE(v, i * 2));
  fs.writeFileSync(out, zlib.gzipSync(Buffer.concat([head, Buffer.from(r.b), top])));
  for (const dm of r.dims) {
    const tp = Buffer.alloc(dm.t.length * 2); dm.t.forEach((v, i) => tp.writeInt16LE(v, i * 2));
    const o2 = out.replace(/\.muw$/, '.d' + dm.d + '.muw');
    fs.writeFileSync(o2, zlib.gzipSync(Buffer.concat([head, Buffer.from(dm.b), tp]))); console.log('dim', dm.d, '->', o2);
  }
  console.log('world', r.W, r.D, r.H, '->', out, fs.statSync(out).size, 'bytes');
})();
