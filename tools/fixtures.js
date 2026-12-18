'use strict';
// Runs the website's own pay and date code on made-up input and saves the answers, so the app's tests can check that
// the app says the same. Run from this folder, next to the dashboard repo: node tools/fixtures.js
process.env.TZ = 'Europe/Amsterdam';
const fs = require('fs'), path = require('path');
const web = path.join(__dirname, '../../dashboard/widgets/');
const out = path.join(__dirname, '../android/app/src/test/resources/');
const save = (name, data) => fs.writeFileSync(out + name, JSON.stringify(data, null, 1) + '\n');
const at = (s) => new Date(s).getTime();

// ---------- Pay (ah.js) ----------
const src = fs.readFileSync(web + 'ah.js', 'utf8').replace(/\r/g, '');
const cut = (a, b) => { const i = src.indexOf(a), j = src.indexOf(b, i); if (i < 0 || j < 0) throw new Error(`ah.js changed: ${a}`); return src.slice(i, j); };
const DAY = 864e5;
const startOfDay = (t) => new Date(t).setHours(0, 0, 0, 0);
const addDays = (t, n) => { const d = new Date(t); d.setDate(d.getDate() + n); return d.getTime(); };
const startOfWeek = (t) => addDays(startOfDay(t), -((new Date(t).getDay() + 6) % 7));
const ah = new Function('startOfDay', 'addDays', 'startOfWeek', `let CFG;
${cut('function parseWage(', 'async function loadWage(')}
${cut('function toMin(', '// Dutch public holidays')}
${cut('const holidayCache', "// What's still missing")}
${cut('const LONG =', 'function render()')}
return { set: (l) => { CFG = parseWage(l); for (const k of Object.keys(holidayCache)) delete holidayCache[k]; }, pay, periodPay, period };`)(startOfDay, addDays, startOfWeek);

const wage = {
  hourlyWage: 15, multipleAllowances: 'highest', holidays: ['newyear', 'easter1', 'easter2', 'christmas1', 'christmas2'], breaks: [],
  allowances: [{ name: 'Sunday', days: ['sun'], from: '00:00', to: '24:00', percent: 50 }, { name: 'Public holiday', days: ['holiday'], from: '00:00', to: '24:00', percent: 100 }],
  paidHours: [{ name: 'ADV hours', percent: 9 }, { name: 'Holiday hours', percent: 11.1 }],
  holidayPayPercent: 8, holidayPayPerPeriod: true, profitSharePercent: 3.46, fixedAllowances: [], netRatio: 0.95,
};
const dec = [2, 5, 9, 12, 16, 18, 23, 30].map((d) => [`2026-12-${String(d).padStart(2, '0')}T17:00`, `2026-12-${String(d).padStart(2, '0')}T21:30`])
  .concat([['2026-12-06T10:00', '2026-12-06T17:00'], ['2026-12-20T08:00', '2026-12-20T13:00'], ['2026-12-26T08:00', '2026-12-26T13:00'], ['2027-01-01T14:30', '2027-01-01T20:00']]);
const P = ['2026-11-30', '2027-01-04'];
const pays = [
  ['December from the design', wage, dec, P],
  ['Across midnight into Sunday', wage, [['2026-12-05T20:00', '2026-12-06T02:00']], P],
  ['Christmas on a Sunday', wage, [['2022-12-25T09:00', '2022-12-25T14:00']], ['2022-12-05', '2023-01-02']],
  ['Night the clock goes forward', wage, [['2027-03-27T22:00', '2027-03-28T05:00']], ['2027-03-01', '2027-03-29']],
  ['Night the clock goes back', wage, [['2026-10-24T22:00', '2026-10-25T05:00']], ['2026-10-05', '2026-11-02']],
  ['Across the end of the period', wage, [['2027-01-03T20:00', '2027-01-04T01:00']], P],
  ['With an unpaid break', { ...wage, breaks: [{ longerThanHours: 4, minutes: 15 }, { longerThanHours: 5.5, minutes: 30 }] }, dec, P],
  ['Allowances added up', { ...wage, multipleAllowances: 'add' }, [['2022-12-25T09:00', '2022-12-25T14:00']], ['2022-12-05', '2023-01-02']],
  ['Evening allowance and fixed amount', { ...wage, allowances: [...wage.allowances, { name: 'Evening', days: ['mon', 'tue', 'wed', 'thu', 'fri', 'sat'], from: '20:00', to: '24:00', percent: 25 }], fixedAllowances: [{ name: 'Travel', amount: 12.5 }] }, dec, P],
  ['Holiday pay kept apart', { ...wage, holidayPayPerPeriod: false }, dec, P],
  ['No shifts', wage, [], P],
].map(([name, w, shifts, [from, to]]) => {
  ah.set(w);
  const list = shifts.map(([a, b]) => ({ start: at(a), end: at(b) })), r = ah.periodPay(list, { start: at(`${from}T00:00`), end: at(`${to}T00:00`) });
  return { name, wage: w, from, to, shifts, gross: r.gross, net: r.net, rows: r.shifts.map((x) => ({ paid: x.paidMin, gross: x.gross })) };
});
const periods = [];
for (const paydays of [['2027-01-11'], ['2026-11-09', '2026-12-07', '2027-01-11'], ['2026-12-10'], ['2027-02-10']]) {
  for (const now of ['2026-10-20', '2026-11-29', '2026-11-30', '2026-12-18', '2026-12-28', '2027-01-03', '2027-01-04', '2027-01-31', '2027-02-01', '2027-03-28']) {
    const p = ah.period(paydays.map((d) => ({ title: 'Salaris', start: at(`${d}T00:00`) })), at(`${now}T15:10`));
    const iso = (t) => new Date(t).toLocaleDateString('sv');
    periods.push({ paydays, now, start: iso(p.start), end: iso(p.end), payday: iso(p.payday), exact: p.exact });
  }
}
save('pay.json', { pays, periods });

// ---------- Dates in words (plan-core.js) ----------
globalThis.window = globalThis;
globalThis.DASH = { store: { get: () => null, set() {} } };
eval(fs.readFileSync(web + 'plan-core.js', 'utf8'));
const NOW = at('2026-12-18T15:10');
const words = ['dentist Tuesday 14:00', 'laundry every sunday 10:00 30 min low', 'call mum in 3 days', 'hand in essay 4-12', 'dec 24 presents', 'gym next monday', 'film tonight',
  'haircut 3pm', 'exam AQM 4 dec 9:00', '30 eggs', '', '14:00', 'Laundry', 'laundry monday', 'friday drinks', 'next friday drinks', 'walk today', 'walk tomorrow at 9', 'post parcel on tuesday',
  'run every day', 'stand-up every weekday 9:30', 'clean weekly', 'rent monthly', 'train every mon wed fri 18:00 1 h', 'pay bill 1-1', 'trip 31-2', 'birthday 4 jan 2028', 'report by friday',
  'meet at 25:00', 'read 1.5 h at 20:00', 'study 90 min 19:00 high energy', 'nap !low', 'day after tomorrow swim', 'in 2 weeks checkup', 'next week plan holiday', 'buy milk and bread',
  'sunday lunch 12.30', 'lunch 12pm', 'alarm 12am', 'Christmas lunch 25 december 12:30', 'every month backup', 'weekdays vitamins', 'every tue,thu class 10:00', 'pick up at 17',
  'version 2.10 notes', 'room 2.14 tuesday', 'may groceries', 'march 3 party', '29 feb party', 'tod tea', 'tmr tea', 'thurs tea', 'wednesday wednesday', 'call at', 'high', 'exam', 'exam maths tomorrow',
  'mow lawn sat 45 minutes', 'swim sat 10:00 for 45 minutes', '  spaces   everywhere  monday ', 'pay 12-13', 'feed cat daily 8:00'];
save('words.json', words.map((input) => { const r = DASH_PLAN.parse(input, NOW); return { input, text: r.text, due: r.due || null, time: r.time || null, dur: r.dur || null, rep: r.rep || null, en: r.en || null, exam: !!r.exam }; }));
console.log(pays.map((p) => `${p.name}: ${p.gross.toFixed(2)}`).join('\n'), periods.length, words.length);
