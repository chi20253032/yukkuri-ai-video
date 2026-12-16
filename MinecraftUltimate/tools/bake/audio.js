// Bakes the episode's generated music loops (BGM) and effects (SFXB) to 16-bit mono WAV files.
// The page renders them with OfflineAudioContext while loading. usage: node audio.js <page.html> <outDir> <prefix>
const fs = require('fs'), path = require('path'), P = require('./page');
function wav(sr, f32) {
  const n = f32.length, b = Buffer.alloc(44 + n * 2);
  b.write('RIFF', 0); b.writeUInt32LE(36 + n * 2, 4); b.write('WAVEfmt ', 8); b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22);
  b.writeUInt32LE(sr, 24); b.writeUInt32LE(sr * 2, 28); b.writeUInt16LE(2, 32); b.writeUInt16LE(16, 34); b.write('data', 36); b.writeUInt32LE(n * 2, 40);
  for (let i = 0; i < n; i++) b.writeInt16LE(Math.max(-32768, Math.min(32767, Math.round(f32[i] * 32767))), 44 + i * 2);
  return b;
}
(async () => {
  const [page, out, prefix] = process.argv.slice(2);
  fs.mkdirSync(out, { recursive: true });
  const { browser, page: p } = await P.open(page);
  const r = await p.evaluate(() => __bake.run(`(async function(){var o={bgm:{},sfx:{}};
    if(!AC)initAudio();
    for(var k in MOODS){var b=await renderMood(k);o.bgm[k]={sr:b.sampleRate,d:Array.from(b.getChannelData(0))};}
    for(var j=0;j<SFXDEF.length;j++){var b2=await renderSfx(SFXDEF[j]);o.sfx[SFXDEF[j][0]]={sr:b2.sampleRate,d:Array.from(b2.getChannelData(0))};}
    return o;})()`));
  let n = 0;
  for (const [k, v] of Object.entries(r.bgm)) { fs.writeFileSync(path.join(out, `${prefix}bgm_${k}.wav`), wav(v.sr, v.d)); n++; }
  for (const [k, v] of Object.entries(r.sfx)) { fs.writeFileSync(path.join(out, `sfx_${k}.wav`), wav(v.sr, v.d)); n++; }
  await browser.close(); console.log(n, 'files');
})().catch(e => { console.error(e); process.exit(1); });
