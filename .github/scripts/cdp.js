// Evaluate JS inside the app's WebView over the DevTools protocol and print console output.
const expr = process.argv[2], listen = +(process.argv[3] || 0);
(async () => {
  const raw = await (await fetch('http://127.0.0.1:9222/json/list')).text(); console.log('CDP raw:', raw.slice(0, 600));
  const list = JSON.parse(raw);
  const pg = list.find(p => p.type === 'page') || list[0];
  if (!pg) { console.log('CDP: no page'); return; }
  console.log('CDP page:', pg.url);
  const ws = new WebSocket(pg.webSocketDebuggerUrl); let id = 0; const wait = {};
  const send = (method, params = {}) => new Promise(r => { const i = ++id; wait[i] = r; ws.send(JSON.stringify({ id: i, method, params })); });
  ws.onmessage = e => { const m = JSON.parse(e.data);
    if (m.id && wait[m.id]) { wait[m.id](m); delete wait[m.id]; }
    else if (m.method === 'Runtime.consoleAPICalled') console.log('CONSOLE', m.params.type, m.params.args.map(a => a.value ?? a.description).join(' '));
    else if (m.method === 'Runtime.exceptionThrown') console.log('EXCEPTION', JSON.stringify(m.params.exceptionDetails).slice(0, 800)); };
  await new Promise(r => ws.onopen = r);
  await send('Runtime.enable');
  const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true });
  console.log('CDP result:', JSON.stringify(r.result?.result?.value ?? r.result));
  await new Promise(r => setTimeout(r, listen * 1000)); ws.close();
})().catch(e => console.log('CDP error', e.message));
