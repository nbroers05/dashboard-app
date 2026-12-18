const C = require('./render.js');
let bad = 0; const ok = (n, x) => { if (!x) bad++; console.log(x ? 'ok  ' : 'FAIL', n); };
let c = new C({}), v = () => c.renderVals();
ok('home AH ' + v().ahWeekLine + ' / ' + v().ahPeriodLine, v().ahWeekLine === '4 h 30 of 14 h');
v().goPay(); ok('AH tile opens pay', v().isPay && !v().canAdd && !v().isHome); { const x = v(), n = (t) => +t.replace(/[^\d.]/g, ''), S = x.paySums.map((p) => n(p.amount)); ok('parts add up to gross ' + S, Math.abs(S.slice(0, 5).reduce((a, b) => a + b, 0) - S[5]) < 0.03); ok('rows add up to shifts', Math.abs(x.payLists.flatMap((l) => l.rows).reduce((a, r) => a + n(r.amount), 0) - S[0]) < 0.02); ok('tile ' + x.payGross + ' week ' + x.payWeek + ' ' + x.periodDone + '+' + x.periodPlanned, n(x.payGross) === Math.round(S[5])); }
v().goBack(); ok('back', v().isHome); v().goData(); c.setState({ metric: 'ah' }); v().goPay(); ok('from data', v().dataNow === 'page'); v().goBack(); ok('back to data', v().isData);
ok('12 groups', v().groups.length === 12); let n = 0;
for (const per of [0, 1, 2]) {
  v().goData(); c.setState({ metric: 'sleep' }); v().periods[per].pick(); n = 0;
  v().groups.forEach((g, i) => g.rows.forEach((r, j) => {
    v().groups[i].rows[j].pick({}); const x = v(); n++;
    const txt = [x.bigNumber, x.bigUnit, x.bigNote, ...x.bars.map((b) => b.value), ...x.ticks.map((t) => t.n)].join(' ');
    const low = x.bars.some((b) => { const s = b.style; return typeof s.height === 'string' ? parseFloat(s.height) > 100.01 || parseFloat(s.height) < 0 : parseFloat(s.margin.split(' ')[2]) > 168 || parseFloat(s.margin.split(' ')[2]) < -7; });
    if (/NaN|undefined|Infinity/.test(txt) || low) ok(['7d', '30d', 'year'][per] + ' ' + x.bigTitle + ' ' + txt.slice(0, 160), false);
    const row = x.groups[i].rows[j]; if (!g.name.startsWith('Money') && row.number !== x.bigNumber) ok('row = chart ' + row.name + row.number + x.bigNumber, false);
    if (per === 0) console.log('     ' + g.name + ': ' + x.bigTitle + ' ' + x.bigNumber + ' ' + x.bigUnit + ' | ' + x.ticks.map((t) => t.n).join(' ') + ' | ' + x.bigNote);
  }));
}
console.log(n, 'measurements,', bad, 'faults');
