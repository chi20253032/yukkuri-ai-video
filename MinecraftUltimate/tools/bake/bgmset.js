// Bakes the BGM collection page's 15 tracks to seamless 22.05 kHz mono WAV loops plus a track list JSON.
// usage: node bgmset.js <bgm.html> <outDir>
const { chromium } = require('playwright'), fs = require('fs'), path = require('path');
(async () => {
  const [page, out] = process.argv.slice(2);
  fs.mkdirSync(out, { recursive: true });
  const b = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
  const p = await b.newPage();
  await p.route('**/*', r => r.request().url().endsWith('/bgm.html') ? r.fulfill({ body: fs.readFileSync(page), contentType: 'text/html; charset=utf-8' }) : r.abort());
  await p.goto('http://bake.local/bgm.html');
  const n = await p.evaluate(() => TRACKS.length);
  const list = [];
  for (let i = 0; i < n; i++) {
    const r = await p.evaluate(async (i) => {
      const t = TRACKS[i], md = t.m, sd = 60 / md.bpm / 2, len = Math.round(32 * sd * 44100);
      const buf = await renderTrack(i, 1), d = buf.getChannelData(0), o = new Float32Array(len);
      for (let k = 0; k < d.length; k++) o[k % len] += d[k];   // wrap the echo tail onto the start: seamless loop
      const h = new Array(len >> 1); for (let k = 0; k < h.length; k++) h[k] = (o[2 * k] + o[2 * k + 1]) * .5;
      return { id: t.id, g: t.g, n: t.n, d: t.d, c: t.c, bpm: md.bpm, pcm: h };
    }, i);
    const pcm = r.pcm, nb = pcm.length, w = Buffer.alloc(44 + nb * 2);
    w.write('RIFF', 0); w.writeUInt32LE(36 + nb * 2, 4); w.write('WAVEfmt ', 8); w.writeUInt32LE(16, 16); w.writeUInt16LE(1, 20); w.writeUInt16LE(1, 22);
    w.writeUInt32LE(22050, 24); w.writeUInt32LE(44100, 28); w.writeUInt16LE(2, 32); w.writeUInt16LE(16, 34); w.write('data', 36); w.writeUInt32LE(nb * 2, 40);
    for (let k = 0; k < nb; k++) w.writeInt16LE(Math.max(-32768, Math.min(32767, Math.round(pcm[k] * 32767))), 44 + k * 2);
    fs.writeFileSync(path.join(out, `col_${r.id}.wav`), w);
    delete r.pcm; r.sec = nb / 22050; list.push(r);
  }
  fs.writeFileSync(path.join(out, 'bgmset.json'), JSON.stringify(list));
  await b.close(); console.log(list.length, 'tracks');
})().catch(e => { console.error(e); process.exit(1); });
