// Small local renderer, only to look at the screens at full size
const fs = require('fs');
const src = fs.readFileSync('project/Main.dc.html', 'utf8');
const js = src.match(/data-dc-script[^>]*>([\s\S]*?)<\/script>/)[1];
class DCLogic { constructor(p) { this.props = p; } setState(u) { Object.assign(this.state, typeof u === 'function' ? u(this.state) : u); } }
const C = new Function('DCLogic', js + ';return Component')(DCLogic);
module.exports = C;
const tpl = src.slice(src.indexOf('</helmet>') + 9, src.indexOf('</x-dc>'));
const dir = '../../../design-language/system/uploads/';
const up = 'file:///' + dir.replace(/ /g, '%20');
const map = { '35fbf6cd795667a36781284815a0b356': 'clouds.webp', 'caa8cd88421937dd4d631008ec0613fd': 'water.webp', 'a655a14a59b32dfabdabf26e776689ad': 'shade.webp', '7b8bf3a9a7aab0df0180a04f9d5b3f23': 'sea.webp', '608b25962b1b2a1e617ef45aef3de433': 'market.webp', '1876f53c22b0efabe0469d11a82e0fc4': 'walker-and-crow.svg' };
const missing = new Set();
const get = (p, c) => { p = p.trim(); if (p === 'true') return true; if (p === 'false') return false; if (/^\d+$/.test(p)) return +p; let v = c; for (const k of p.split('.')) { if (v == null || !(k in Object(v))) { missing.add(p); return undefined; } v = v[k]; } return v; };
const css = (o) => Object.entries(o).filter(([, v]) => v !== undefined).map(([k, v]) => k.replace(/[A-Z]/g, (m) => '-' + m.toLowerCase()) + ':' + (typeof v === 'number' && !/opacity|flex|fontWeight|lineHeight|zIndex/.test(k) ? v + 'px' : v)).join(';');
const fill = (t, c) => t
  .replace(/(\s[\w-]+)="\{\{([^}]*)\}\}"/g, (_, a, p) => { const v = get(p, c); if (typeof v === 'function' || v === undefined) return ''; if (/checked|disabled/.test(a)) return v ? a : ''; return a + '="' + String(v && typeof v === 'object' ? css(v) : v).replace(/"/g, '&quot;') + '"'; })
  .replace(/\{\{([^}]*)\}\}/g, (_, p) => '<span>' + (get(p, c) ?? '') + '</span>');
function rend(t, c) {
  let out = '', m;
  while ((m = /<sc-(for|if)\b([^>]*)>/.exec(t))) {
    out += fill(t.slice(0, m.index), c);
    const i = m.index + m[0].length, r2 = new RegExp('<(/?)sc-' + m[1] + '\\b[^>]*>', 'g');
    let d = 1, e; r2.lastIndex = i;
    while (d && (e = r2.exec(t))) d += e[1] ? -1 : 1;
    const body = t.slice(i, e.index);
    if (m[1] === 'if') { if (get(m[2].match(/value="\{\{([^}]*)\}\}"/)[1], c)) out += rend(body, c); }
    else { const l = get(m[2].match(/list="\{\{([^}]*)\}\}"/)[1], c) || [], as = m[2].match(/as="(\w+)"/)[1]; for (const x of l) out += rend(body, { ...c, [as]: x }); }
    t = t.slice(r2.lastIndex);
  }
  return out + fill(t, c);
}
if (require.main === module) {
  const font = fs.readdirSync(dir).find((f) => /\.(woff2?|ttf|otf)$/.test(f));
  const sheet = fs.readFileSync('painted.css', 'utf8').replace(/\/_blob\/e289aaf49a3a3c1998b3cdb9f1aa8959/g, up + font);
  const shots = { home: {}, homeeve: { theme: 'evening' }, pay: { screen: 'pay' }, payeve: { screen: 'pay', theme: 'evening' }, planner: { screen: 'planner' }, month: { screen: 'planner', month: true, day: 20 }, sheet: { screen: 'planner', event: 'gym18' }, data: { screen: 'data' }, datamonth: { screen: 'data', metric: 'steps', period: 'month', theme: 'evening' }, mood: { screen: 'data', metric: 'mood' }, year: { screen: 'data', metric: 'ah', period: 'month' }, all: { screen: 'data', groups: 'work,places,computer' }, money: { screen: 'data', metric: 'out', groups: 'money,weather,checkins', theme: 'evening' }, planeve: { screen: 'planner', theme: 'evening' } };
  for (const tall of [0, 1]) for (const [n, p] of Object.entries(shots)) {
    let h = rend(tpl, new C(tall ? { ...p, high: 2500 } : p).renderVals());
    for (const k in map) h = h.split('/_blob/' + k).join(up + map[k]);
        fs.writeFileSync('out/' + n + (tall ? '-tall' : '') + '.html', '<!doctype html><meta charset=utf8><link rel=stylesheet href="https://fonts.googleapis.com/css2?family=Archivo:wdth,wght@62..125,400..900&family=Arimo:wght@400..700&display=swap"><style>' + sheet + 'body{margin:0;display:flex}.pt-page{flex:none}</style>' + h);
  }
  console.log('unknown names:', [...missing]);
}
