// Opens an episode page in Chromium with a hook that exposes engine internals as window.__bake.
// The hook is inserted just before the page's own test API (window.__mc=...), inside the engine closure.
const { chromium } = require('playwright'), fs = require('fs'), path = require('path');
const HOOK = 'window.__bake={get:function(n){return eval(n);},run:function(c){return eval(c);}};';
exports.open = async function (pageFile) {
  const html = fs.readFileSync(pageFile, 'utf8');
  if (html.indexOf('window.__mc={') < 0) throw new Error('no __mc in ' + pageFile);
  const hooked = html.replace('window.__mc={', HOOK + 'window.__mc={');
  const dir = path.dirname(path.resolve(pageFile));
  const b = await chromium.launch({ args: ['--use-gl=swiftshader', '--enable-unsafe-swiftshader', '--autoplay-policy=no-user-gesture-required'] });
  const p = await b.newPage({ viewport: { width: 960, height: 540 } });
  await p.route('**/*', r => {
    const u = new URL(r.request().url());
    if (u.pathname.endsWith('/__page.html')) return r.fulfill({ body: hooked, contentType: 'text/html; charset=utf-8' });
    if (u.pathname.endsWith('/three.min.js') && process.env.THREE_JS) return r.fulfill({ body: fs.readFileSync(process.env.THREE_JS), contentType: 'text/javascript' });
    const f = path.join(dir, path.basename(u.pathname));
    if (u.protocol === 'http:' && fs.existsSync(f)) return r.fulfill({ body: fs.readFileSync(f), contentType: f.endsWith('.js') ? 'text/javascript' : 'text/html' });
    return r.abort();
  });
  await p.goto('http://bake.local/__page.html?native=1');
  await p.waitForFunction(() => window.__bake && document.getElementById('load') && !document.getElementById('load').disabled, null, { timeout: 300000 });
  return { browser: b, page: p };
};
