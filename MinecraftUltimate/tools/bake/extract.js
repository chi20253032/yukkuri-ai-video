// Pulls the episode JavaScript out of an app asset page so bake scripts can evaluate parts of it.
const fs = require('fs');
exports.js = function (page) {
  const s = fs.readFileSync(page, 'utf8');
  return [...s.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1]).join('\n');
};
// Returns the source of `function name(...){...}` (brace matched, strings/regex-light).
exports.fn = function (src, name, from = 0) {
  const i = src.indexOf('function ' + name + '(', from);
  if (i < 0) throw new Error('missing ' + name);
  let d = 0, j = src.indexOf('{', i);
  for (let k = j; k < src.length; k++) {
    const c = src[k];
    if (c === "'" || c === '"') { const q = c; k++; while (src[k] !== q) { if (src[k] === '\\') k++; k++; } continue; }
    if (c === '{') d++; else if (c === '}') { d--; if (!d) return src.slice(i, k + 1); }
  }
  throw new Error('unbalanced ' + name);
};
