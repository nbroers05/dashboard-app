class Component extends DCLogic {
constructor(props) {
super(props);
const ev = (props.theme ?? 'day') === 'evening';
this.state = {
screen: props.screen ?? 'home', draft: props.draft ?? '', message: '', laterOpen: ev, checkin: props.checkin === true, done: ev ? 3 : 1,
picks: props.checkin === true ? { Mood: 4, Energy: 2 } : {},
sel: Number(props.day ?? 18), month: props.month === true, open: props.event ?? '', undo: null,
metric: props.metric ?? 'sleep', period: props.period ?? 'week', bar: -1, listOpen: false, groups: String(props.groups ?? '').split(',').filter(Boolean),
tasks: [
{ id: 1, name: 'Logbook week 7', sub: '4 days late', late: true, day: 0, done: ev },
{ id: 2, name: 'Reading assignment chapter 5', sub: 'Hand in before 23:59', day: 0, done: ev },
{ id: 3, name: 'Post the parcel', sub: '', day: 0, done: ev },
{ id: 4, name: 'Present for Grandma', sub: 'Tomorrow', day: 1 },
{ id: 5, name: 'Laundry', sub: 'Sunday', day: 2 },
{ id: 6, name: 'Book train tickets', sub: 'Monday', day: 3 }
],
events: [
...[2, 5, 9, 12, 16, 18, 23, 30].map((d) => ({ id: 'ah' + d, d, from: 17, to: 21.5, name: 'Appie', kind: 'ah', extra: 'Leave at 16:35', where: 'Work calendar' })),
...[20, 26].map((d) => ({ id: 'ah' + d, d, from: 8, to: 13, name: 'Appie', kind: 'ah', extra: 'Leave at 07:35', where: 'Work calendar' })),
...[4, 7, 11, 14, 18].map((d) => ({ id: 'st' + d, d, from: 10.25, to: 12, name: 'Statistics lecture', kind: 'school', extra: 'Room 2.14', where: 'School timetable' })),
...[3, 10, 17].map((d) => ({ id: 'wg' + d, d, from: 9, to: 10.75, name: 'Work group', kind: 'school', extra: 'Room 0.08', where: 'School timetable' })),
...[1, 8, 15, 18, 21, 28].map((d) => ({ id: 'gym' + d, d, from: 13, to: 14.25, name: 'Gym', kind: 'own', extra: '', where: 'Your own appointment' })),
{ id: 'ah6', d: 6, from: 10, to: 17, name: 'Appie', kind: 'ah', extra: 'Leave at 09:35', where: 'Work calendar' },
{ id: 'ah32', d: 32, from: 14.5, to: 20, name: 'Appie', kind: 'ah', extra: 'Leave at 14:05', where: 'Work calendar' },
{ id: 'film', d: 19, from: 20, to: 23, name: 'Film night', kind: 'own', extra: 'At home', where: 'Your own appointment' },
{ id: 'gran', d: 20, from: 18, to: 20.5, name: 'Dinner at Grandma\'s', kind: 'own', extra: 'Leave at 17:25', where: 'Your own appointment' },
{ id: 'xmas', d: 25, from: 12.5, to: 17, name: 'Christmas lunch', kind: 'own', extra: '', where: 'Your own appointment' },
{ id: 'nye', d: 31, from: 20.5, to: 24, name: 'New Year\'s Eve', kind: 'own', extra: '', where: 'Your own appointment' }
]
};
}
date(d) { return new Date(2026, 11, d); }
long(d) {
const t = this.date(d);
return ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'][t.getDay()] + ' ' + t.getDate() + ' ' + ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'][t.getMonth()];
}
hm(x) { const m = Math.round(x * 60); return String(Math.floor(m / 60) % 24).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0'); }
guess(text, base) {
const days = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'];
let name = text.trim(), day = Math.max(0, base || 0);
const time = name.match(/\b([01]?\d|2[0-3])[:.]([0-5]\d)\b/);
if (time) name = name.replace(time[0], '');
const word = name.match(/\b(today|tomorrow|sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b/i);
if (word) {
name = name.replace(word[0], '');
const w = word[0].toLowerCase();
day = w === 'today' ? 0 : w === 'tomorrow' ? 1 : ((days.indexOf(w) - 5 + 7) % 7 || 7);
}
let when = day === 0 ? 'today' : day === 1 ? 'tomorrow' : this.long(18 + day);
name = name.replace(/\s+(at|on)\s*$/i, '').replace(/\s+/g, ' ').trim();
if (time) when += ' at ' + time[1].padStart(2, '0') + ':' + time[2];
return { name: name ? name[0].toUpperCase() + name.slice(1) : 'New task', day, when, at: time ? +time[1] + time[2] / 60 : null };
}
planner(s, ev, show) {
const all = [...s.events, ...s.tasks.filter((t) => t.at != null).map((t) => ({ id: 't' + t.id, d: 18 + t.day, from: t.at, to: Math.min(24, t.at + 1), name: t.name, kind: 'own', extra: '', where: 'Your own appointment' }))];
const monday = (d) => d - ((this.date(d).getDay() + 6) % 7);
const start = s.month ? 0 : monday(s.sel), count = s.month ? 35 : 7;
const days = Array.from({ length: count }, (_, i) => start + i).map((d) => {
const list = all.filter((e) => e.d === d).sort((a, b) => a.from - b.from), on = d === s.sel, today = d === 18, out = d < 1 || d > 31;
return {
n: this.date(d).getDate(), on: on ? 'true' : 'false',
label: this.long(d) + (today ? ', today' : '') + ', ' + (list.length ? list.map((e) => e.name).join(', ') : 'nothing planned'),
pick: () => this.setState({ sel: d }),
marks: list.slice(0, 3).map((e) => ({ style: { display: 'block', height: 6, width: e.kind === 'ah' ? 14 : 6, borderRadius: 3, background: on ? 'var(--on-paint)' : e.kind === 'ah' ? 'var(--ah)' : 'var(--muted)' } })),
style: { display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 5, minWidth: 0, height: s.month ? 48 : 58, padding: 0, cursor: 'pointer', borderRadius: 8,
border: today && !on ? '2px solid var(--accent)' : '2px solid transparent', background: on ? 'var(--fill-paint)' : 'none', color: on ? 'var(--on-paint)' : out ? 'var(--muted)' : 'var(--ink)', font: (on || today ? '700' : '400') + ' 18px/1 var(--font-words)' }
};
});
const PX = 46, list = all.filter((e) => e.d === s.sel).sort((a, b) => a.from - b.from), isToday = s.sel === 18, now = ev ? 22 + 1 / 6 : 15 + 1 / 6;
let lo = list.length ? Math.floor(list[0].from) : 9, hi = list.length ? Math.ceil(Math.max(...list.map((e) => e.to))) : 10;
if (isToday) { lo = Math.min(lo, Math.floor(now)); hi = Math.max(hi, Math.ceil(now)); }
const events = list.map((e) => {
const clash = list.filter((o) => o.from < e.to && e.from < o.to), k = clash.indexOf(e), n = clash.length;
return { name: e.name, cls: 'pt-event' + (e.kind === 'ah' ? ' is-ah' : e.kind === 'own' ? ' is-paint' : ''), line: this.hm(e.from) + ' to ' + this.hm(e.to) + (e.extra ? '. ' + e.extra + '.' : ''),
open: () => this.setState({ open: e.id }),
style: { position: 'absolute', boxSizing: 'border-box', overflow: 'hidden', top: (e.from - lo) * PX + 1, height: (e.to - e.from) * PX - 2, left: 'calc(52px + (100% - 52px) * ' + k / n + ')', width: 'calc((100% - 52px) / ' + n + ' - ' + (n > 1 ? 2 : 0) + 'px)', textAlign: 'left', cursor: 'pointer', fontFamily: 'var(--font-words)', fontSize: 16, ...(e.kind === 'school' ? { color: 'var(--ink)' } : {}), display: 'flex', flexDirection: 'column', justifyContent: 'flex-start' } };
});
const day = s.tasks.filter((t) => t.day === s.sel - 18 && t.at == null);
const open = all.find((e) => e.id === s.open);
const change = (fn, message) => this.setState((p) => ({ events: p.events.map((e) => e.id === p.open ? fn(e) : e).filter(Boolean), tasks: p.tasks.map((t) => 't' + t.id === p.open ? fn(t, true) : t).filter(Boolean), open: '', message, undo: { events: p.events, tasks: p.tasks } }));
const num = (n) => ['Nothing', 'One thing', 'Two things', 'Three things', 'Four things'][n] || n + ' things';
const a = this.date(start), b = this.date(start + 6), M = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
return {
rangeName: s.month ? 'December 2026' : a.getDate() + (a.getMonth() === b.getMonth() ? '' : ' ' + M[a.getMonth()]) + ' to ' + b.getDate() + ' ' + M[b.getMonth()],
isWeek: !s.month, monthButton: s.month ? 'Week' : 'Month', toggleMonth: () => this.setState((p) => ({ month: !p.month })),
noBack: start <= 0, noForward: start >= 28, weekBack: () => this.setState((p) => ({ sel: p.sel - 7 })), weekForward: () => this.setState((p) => ({ sel: p.sel + 7 })),
dayNames: ['Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa', 'Su'].map((n) => ({ n })), days,
dayTitle: this.long(s.sel) + (isToday ? ', today' : ''), daySummary: list.length ? num(list.length) + ' planned, from ' + this.hm(list[0].from) + ' to ' + this.hm(Math.max(...list.map((e) => e.to))) + '.' : 'Nothing planned, the whole day is free.',
hasEvents: list.length > 0, events, hours: Array.from({ length: hi - lo + 1 }, (_, i) => ({ n: isToday && Math.abs(lo + i - now) < 0.45 ? '' : this.hm(lo + i), style: { position: 'absolute', left: 0, right: 0, top: i * PX, height: 0 } })),
timelineStyle: { position: 'relative', height: (hi - lo) * PX, margin: '22px 0 8px', background: 'repeating-linear-gradient(var(--line) 0 1px, transparent 1px ' + PX + 'px) 52px 0 / calc(100% - 52px) 100% no-repeat' },
showNow: isToday, nowText: this.hm(now), nowStyle: { position: 'absolute', left: 0, right: 0, top: (now - lo) * PX, height: 2, marginTop: -1, background: 'var(--accent)', pointerEvents: 'none' },
dayTasks: day.map(show), noDayTasks: day.length === 0,
deadlines: [...s.tasks.filter((t) => t.id < 3 && !t.done).map((t) => t.late ? { name: t.name, date: 'Was due on Monday 14 December', left: '4 days late', late: true } : { name: t.name, date: 'Today before 23:59', left: 'today' }),
{ name: 'Essay, first draft', date: 'Monday 4 January', left: 'in 17 days' }, { name: 'Statistics exam', date: 'Tuesday 12 January', left: 'in 25 days' }].map((d) => ({ ...d, style: { flex: 'none', fontWeight: 700, color: d.late ? 'var(--late)' : 'var(--ink)' } })),
eventOpen: !!open, closeEvent: () => this.setState({ open: '' }),
openName: open ? open.name : '', openWhen: open ? this.long(open.d) + ', ' + this.hm(open.from) + ' to ' + this.hm(open.to) : '', openExtra: open ? open.extra : '', openWhere: open ? open.where : '',
openOwn: !!open && open.kind === 'own', openFixed: !!open && open.kind !== 'own',
moves: open ? [19, 20, 21, 22, 23, 24].filter((d) => d !== open.d).slice(0, 4).map((d) => ({ n: this.long(d).slice(0, 3) + ' ' + d, pick: () => change((x, task) => task ? { ...x, day: d - 18, sub: this.long(d) + ' at ' + this.hm(x.at) } : { ...x, d }, 'Moved to ' + this.long(d) + '.') })) : [],
remove: () => change(() => null, 'Deleted.')
};
}
ahHours(s, ev) {
const WAGE = 15; // made-up wage
const now = 18 + (ev ? 22 + 1 / 6 : 15 + 1 / 6) / 24, len = (l) => l.reduce((x, e) => x + e.to - e.from, 0), isDone = (e) => e.d + e.to / 24 <= now;
const f = (v) => Math.floor(v) + ' h' + (v % 1 ? ' ' + String(Math.round(v % 1 * 60)).padStart(2, '0') : '');
const eur = (v) => '€ ' + v.toLocaleString('en-GB', { minimumFractionDigits: 2, maximumFractionDigits: 2 }), eur0 = (v) => '€ ' + Math.round(v).toLocaleString('en-GB');
const bonus = (d) => [25, 26, 32].includes(d) ? 100 : this.date(d).getDay() === 0 ? 50 : 0, pay = (e) => (e.to - e.from) * WAGE * (1 + bonus(e.d) / 100), money = (l) => l.reduce((x, e) => x + pay(e), 0);
const period = s.events.filter((e) => e.kind === 'ah' && e.d >= 0 && e.d <= 34).sort((a, b) => a.d - b.d), week = period.filter((e) => e.d >= 14 && e.d <= 20);
const done = period.filter(isDone), todo = period.filter((e) => !isDone(e)), weekDone = week.filter(isDone);
const shifts = money(period), adv = shifts * 0.09, hol = shifts * 0.111, base = shifts + adv + hol, allow = base * 0.08, profit = base * 0.0346, gross = base + allow + profit;
const rows = (l) => l.map((e) => ({ day: this.long(e.d), times: this.hm(e.from) + ' to ' + this.hm(e.to) + ', ' + f(e.to - e.from), extra: bonus(e.d) === 100 ? 'Public holiday, +100%' : bonus(e.d) ? 'Sunday, +50%' : '', amount: eur(pay(e)) }));
return { ahDone: f(len(weekDone)), ahWeekLine: f(len(weekDone)) + ' of ' + f(len(week)), ahPeriodLine: f(len(done)) + ' of ' + f(len(period)),
weekPlanned: f(len(week) - len(weekDone)), periodDone: f(len(done)), periodPlanned: f(len(todo)),
payGross: eur0(gross), payNet: eur0(gross * 0.95), payWeek: eur0(money(week)),
weekBars: ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((day, i) => {
const l = week.filter((e) => e.d === 14 + i), h = len(l), ok = l.every(isDone);
return { day, n: h ? this.hm(h).replace(/^0/, '') : '', dayStyle: { flex: 1, minWidth: 0, fontWeight: i === 4 ? 700 : 400 }, style: { display: 'block', width: '100%', height: h ? Math.round(h * 13) : 3, borderRadius: '4px 4px 0 0', background: !h ? '#001b2640' : ok ? 'linear-gradient(#fff, #d8eaf2)' : '#00506f' } };
}),
paySums: [
{ name: 'Your shifts', sub: f(len(period)) + ', at ' + eur(WAGE) + ' an hour', amount: eur(shifts) },
{ name: 'ADV hours paid out', sub: f(Math.round(adv / WAGE * 60) / 60), amount: eur(adv) },
{ name: 'Holiday hours paid out', sub: f(Math.round(hol / WAGE * 60) / 60), amount: eur(hol) },
{ name: 'Holiday allowance', sub: '8%', amount: eur(allow) },
{ name: 'Profit share (WUK)', sub: '3.46%', amount: eur(profit) },
{ name: 'Gross', sub: 'This week ' + eur(money(week)), amount: eur(gross), strong: true },
{ name: 'Net, estimated', sub: '95% of gross, from your payslips', amount: eur(gross * 0.95), strong: true }
].map((p) => ({ ...p, style: p.strong ? { fontWeight: 700 } : {} })),
payLists: [{ title: 'Still to come', total: f(len(todo)) + ', ' + eur(money(todo)), rows: rows(todo) }, { title: 'Worked', total: f(len(done)) + ', ' + eur(money(done)), rows: rows([...done].reverse()) }].filter((l) => l.rows.length) };
}
data(s) {
if (!this.sets) {
let r = 7;
const rnd = () => (r = (r * 16807) % 2147483647) / 2147483647;
const make = (fn) => Array.from({ length: 60 }, (_, i) => fn(i, new Date(2026, 9, 19 + i).getDay()));
const ah = make((i, w) => i > 42 ? ([2, 5, 9, 12, 16].includes(i - 42) ? 4.5 : i === 48 ? 7 : 0) : w === 3 || w === 6 ? 4.5 : w === 0 && i % 4 < 2 ? 5 : 0);
this.sets = {
sleep: { name: 'Sleep', day: make((i, w) => 6.2 + rnd() * 1.7 + (w === 0 || w === 6 ? 0.9 : 0)), year: [7.1, 7.0, 7.3, 7.2, 7.4, 7.0, 7.9, 8.0, 7.3, 7.1, 7.2], unit: 'a night', f: 'h' },
steps: { name: 'Steps', day: make(() => Math.round(4200 + rnd() * 8200)), year: [7100, 7400, 8200, 8600, 9100, 8800, 10400, 9900, 8700, 8300, 7900], unit: 'a day', f: 'n' },
mood: { name: 'Mood', day: make(() => Math.round((2.8 + rnd() * 1.7) * 10) / 10), year: [3.3, 3.4, 3.5, 3.6, 3.8, 3.5, 4.0, 4.0, 3.6, 3.5, 3.6], unit: 'on average, of 5', f: 'd' },
ah: { name: 'AH hours', day: ah, year: [38, 41, 45, 36, 40, 32, 71, 66, 42, 39, 44], unit: 'worked', f: 'h', sum: true },
phone: { name: 'Phone', day: make(() => 2.1 + rnd() * 2.8), year: [3.6, 3.7, 3.4, 3.3, 3.2, 3.5, 3.0, 2.9, 3.4, 3.6, 3.5], unit: 'a day', f: 'h' },
pc: { name: 'PC', day: make((i, w) => 1.5 + rnd() * 4 + (w === 0 ? 1 : 0)), year: [4.2, 4.0, 3.8, 3.6, 3.3, 3.9, 2.4, 2.6, 3.7, 4.1, 4.3], unit: 'a day', f: 'h' },
music: { name: 'Music', day: make(() => 0.4 + rnd() * 2.3), year: [41, 38, 44, 46, 43, 49, 37, 35, 47, 45, 42], unit: 'listened', f: 'h', sum: true },
films: { name: 'Films', day: make((i, w) => (w === 6 || (w === 2 && i % 3 === 0)) ? 1 : 0), year: [7, 6, 5, 8, 4, 6, 9, 10, 6, 7, 6], unit: 'watched', f: 'n', sum: true }
};
const avg = (id, name, group, unit, f, base, spread, more) => { this.sets[id] = { name, group, unit, f, day: make(() => base * (1 - spread + 2 * spread * rnd())), year: Array.from({ length: 11 }, () => base * (1 + spread * (rnd() - 0.5))), ...more }; };
const tot = (id, name, group, unit, f, base, spread, more) => { const whole = f === 'n'; this.sets[id] = { name, group, unit, f, sum: true, day: make(() => { const x = base * (1 - spread + 2 * spread * rnd()); return whole ? Math.floor(x + rnd()) : x; }), year: Array.from({ length: 11 }, () => { const x = base * 30 * (0.8 + 0.4 * rnd()); return whole ? Math.round(x) : x; }), ...more }; };
const flag = (id, name, group, days, year) => { this.sets[id] = { name, group, unit: 'days', f: 'n', sum: true, day: make((i, w) => days(i - 42, w) ? 1 : 0), year }; };
const month = (id, name, year) => { this.sets[id] = { name, group: 'money', unit: 'this month', f: 'e', sum: true, monthly: true, day: [], year }; };
avg('hrRest', 'Resting heart rate', 'body', 'beats a minute', 'n', 58, 0.05, { range: [50, 60, 70] });
avg('hr', 'Average heart rate', 'body', 'beats a minute', 'n', 76, 0.07, { range: [60, 80, 100] });
for (const [id, name, base] of [['energy', 'Energy', 3.2], ['focus', 'Focus', 3.1], ['stress', 'Stress', 2.5]]) avg(id, name, 'checkins', 'on average, of 5', 'd', base, 0.25, { range: [1, 3, 5] });
tot('checkins', 'Check-ins filled in', 'checkins', 'times', 'n', 2.2, 0.3);
tot('prompts', 'Check-in notifications', 'checkins', 'times', 'n', 3, 0);
tot('answered', 'Filled in after a notification', 'checkins', 'times', 'n', 1.6, 0.4);
flag('lectures', 'Lectures', 'work', (d, w) => [1, 4, 5].includes(w) && d < 19, [8, 12, 11, 9, 10, 3, 0, 0, 11, 13, 12]); this.sets.lectures.unit = 'times';
tot('events', 'Appointments', 'work', 'times', 'n', 1.8, 0.6);
flag('deadlines', 'Deadlines', 'work', (d) => [-20, -9, 1, 8, 14].includes(d), [2, 4, 5, 3, 4, 5, 0, 0, 3, 5, 4]); this.sets.deadlines.unit = 'times';
flag('exams', 'Exams', 'work', (d) => [-25, -3].includes(d), [1, 0, 2, 1, 0, 3, 1, 0, 0, 2, 1]); this.sets.exams.unit = 'times';
avg('pcOn', 'PC switched on', 'computer', 'a day', 'h', 6.4, 0.35);
tot('gaming', 'Gaming on Steam', 'computer', 'played', 'h', 0.7, 1);
tot('web', 'Websites opened', 'computer', 'times', 'n', 140, 0.5);
tot('notes', 'Notifications', 'computer', 'times', 'n', 62, 0.4);
tot('claudeChats', 'Chats with Claude', 'computer', 'chats', 'n', 2.5, 0.7);
tot('claudeMsgs', 'Messages to Claude', 'computer', 'messages', 'n', 24, 0.7);
tot('boots', 'PC started', 'computer', 'times', 'n', 1.4, 0.4);
flag('crashes', 'PC crashed', 'computer', (d) => [-11, 6].includes(d), [0, 1, 0, 0, 2, 0, 1, 0, 0, 1, 0]); this.sets.crashes.unit = 'times';
tot('videos', 'Videos watched', 'youtube', 'videos', 'n', 11, 0.6);
tot('ytSearch', 'YouTube searches', 'youtube', 'times', 'n', 3, 0.8);
tot('episodes', 'Episodes watched', 'films', 'episodes', 'n', 1.3, 0.9);
avg('home', 'At home', 'places', 'a day', 'h', 16.5, 0.15); avg('atWork', 'At work', 'places', 'a day', 'h', 1.5, 0.9); avg('away', 'Somewhere else', 'places', 'a day', 'h', 3.4, 0.5); avg('travel', 'On the way', 'places', 'a day', 'h', 1.1, 0.5);
tot('ov', 'In public transport', 'places', 'travelled', 'h', 0.5, 0.9); tot('ovTrips', 'Public transport trips', 'places', 'trips', 'n', 1.1, 0.8);
tot('visits', 'Places visited', 'places', 'visits', 'n', 2.8, 0.5); tot('photos', 'Photos taken', 'places', 'photos', 'n', 6, 0.9); tot('photosGeo', 'Photos with a place', 'places', 'photos', 'n', 4.2, 0.9);
tot('sent', 'Messages sent', 'social', 'messages', 'n', 58, 0.5); tot('received', 'Messages received', 'social', 'messages', 'n', 96, 0.5); tot('snapText', 'Sent on Snapchat', 'social', 'messages', 'n', 14, 0.6); tot('snaps', 'Snaps sent', 'social', 'snaps', 'n', 9, 0.6); tot('google', 'Google searches', 'social', 'times', 'n', 17, 0.5);
month('out', 'Money out', [640, 590, 710, 680, 620, 750, 980, 1040, 700, 690, 730, 410]); month('in', 'Money in', [760, 810, 890, 720, 800, 650, 1390, 1310, 840, 780, 870, 460]);
month('groceries', 'Groceries', [150, 140, 165, 158, 149, 171, 190, 182, 160, 155, 168, 92]); month('food', 'Food and drink', [85, 78, 96, 104, 90, 120, 160, 171, 98, 88, 101, 63]); month('online', 'Online shopping', [110, 70, 130, 95, 80, 140, 120, 160, 105, 125, 180, 90]); month('transport', 'Transport', [42, 39, 51, 47, 44, 58, 72, 66, 49, 45, 50, 28]);
avg('tmax', 'Warmest of the day', 'weather', '°C on average', 'd', 8, 0.35, { range: [0, 15, 30], year: [6, 7.4, 10.8, 14.2, 18.5, 21.3, 23.6, 23.1, 19.4, 15, 10.1] });
avg('tmin', 'Coldest of the day', 'weather', '°C on average', 'd', 3, 0.8, { range: [-5, 5, 15], year: [0.8, 1.1, 3.2, 5.6, 9.4, 12.2, 14.1, 13.8, 11.2, 8, 4.4] });
tot('rain', 'Rain', 'weather', 'mm', 'n', 2.4, 1); tot('sun', 'Sunshine', 'weather', 'of sun', 'h', 1.9, 0.9); avg('cloud', 'Clouds', 'weather', 'of the sky', 'p', 71, 0.3); avg('wind', 'Hardest wind', 'weather', 'km/h on average', 'n', 27, 0.4);
avg('daylight', 'Daylight', 'weather', 'a day', 'h', 8, 0.02, { year: [8.2, 9.8, 11.8, 13.9, 15.7, 16.7, 16.2, 14.6, 12.7, 10.7, 8.8] });
flag('teaching', 'Teaching weeks', 'calendar', (d, w) => w > 0 && w < 6 && d < 19, [15, 20, 18, 16, 14, 8, 0, 0, 22, 21, 20]); flag('examWeeks', 'Exam weeks', 'calendar', (d, w) => w > 0 && w < 6 && d < -18, [5, 0, 5, 0, 0, 10, 5, 0, 0, 5, 0]); flag('school', 'School holidays', 'calendar', () => false, [3, 9, 0, 9, 7, 0, 31, 30, 0, 9, 0]); flag('holidays', 'Public holidays', 'calendar', () => false, [1, 0, 0, 3, 3, 0, 0, 0, 0, 0, 0]);
avg('moon', 'Moon lit up', 'calendar', 'on average', 'p', 50, 0.1, { day: make((i) => 50 - 50 * Math.cos((i - 23) / 29.53 * 2 * Math.PI)), year: [51, 49, 50, 50, 51, 49, 50, 50, 49, 51, 50] });
for (const [id, group] of Object.entries({ sleep: 'body', steps: 'body', mood: 'checkins', ah: 'work', phone: 'computer', pc: 'computer', music: 'music', films: 'films' })) this.sets[id].group = group;
this.sets.mood.range = [1, 3, 5];
}
const sum = (a) => a.reduce((x, y) => x + y, 0), mean = (a) => sum(a) / a.length;
const fmt = (m, v) => {
if (m.f === 'h') { const t = Math.round(v * 60); return v >= 24 ? Math.round(v) + ' h' : Math.floor(t / 60) + ' h ' + String(t % 60).padStart(2, '0'); }
return m.f === 'd' ? v.toFixed(1) : (m.f === 'e' ? '€ ' : '') + Math.round(v).toLocaleString('en-GB') + (m.f === 'p' ? '%' : '');
};
const m = this.sets[s.metric], P = m.monthly ? 'year' : s.period, N = P === 'week' ? 7 : 30;
const MON = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
const vals = (m, per = P) => m.monthly ? m.year : per === 'year' ? [...m.year, m.sum ? sum(m.day.slice(-17)) : mean(m.day.slice(-17))] : m.day.slice(per === 'week' ? -7 : -30);
const total = (m, v) => m.sum ? sum(v) : mean(v);
const v = vals(m), isMood = !!m.range, rg = m.range;
const shown = (x) => fmt(x, x.monthly && s.period !== 'year' ? x.year[11] : total(x, vals(x, s.period))), unitOf = (x) => x.monthly && s.period === 'year' ? 'this year' : shown(x) === '1' ? x.unit.replace(/s$/, '') : x.unit;
const nice = (x) => { const p = 10 ** Math.floor(Math.log10(x)); return (p >= 10 ? [1, 1.2, 1.6, 2, 4, 6, 8, 10] : [1, 2, 4, 6, 8, 10]).find((k) => k * p >= x) * p; };
const hiV = Math.max(...v), top = hiV <= 0 ? 2 : Math.max(nice(hiV), m.f === 'h' ? 1 : 2);
const tick = (x) => m.f === 'h' ? x + ' h' : (m.f === 'e' ? '€' : '') + (x >= 1000 ? x / 1000 + 'k' : x) + (m.f === 'p' ? '%' : '');
const label = (i) => P === 'year' ? MON[i] + (i === 11 ? ', so far' : '') : this.long(18 - N + i);
const bars = v.map((x, i) => {
const on = s.bar === i, h = isMood ? (x - rg[0]) / (rg[2] - rg[0]) * 100 : x / top * 100, dot = P === 'month' ? 9 : 14;
return { name: label(i), value: fmt(m, x), label: label(i) + ', ' + fmt(m, x), on: on ? 'true' : 'false', pick: () => this.setState((p) => ({ bar: p.bar === i ? -1 : i })),
short: P === 'year' ? MON[i][0] : P === 'week' ? this.long(18 - N + i).slice(0, 2) : i % 7 === 1 ? String(this.date(18 - N + i).getDate()) : '',
style: isMood ? { display: 'block', flex: 'none', width: dot, height: dot, margin: '0 auto ' + (h * 1.68 - dot / 2).toFixed(1) + 'px', borderRadius: '50%', background: on || s.bar < 0 ? 'var(--accent)' : 'var(--muted)' }
: { display: 'block', flex: 'none', height: h + '%', borderRadius: P === 'month' ? '3px 3px 0 0' : '4px 4px 0 0', background: on || s.bar < 0 ? 'var(--accent)' : 'var(--bar)' } };
});
let note;
if (s.bar >= 0) note = 'Tap it again for the whole period.';
else if (hiV === 0) note = 'None in this period.';
else if (P === 'year') { const hi = v.indexOf(hiV); note = 'Highest in ' + MON[hi] + ', with ' + fmt(m, v[hi]) + '.' + (m.monthly ? ' Money comes in per month.' : ''); }
else {
const diff = total(m, v) - total(m, m.day.slice(-2 * N, -N)), abs = Math.abs(diff), size = m.f === 'h' && abs < 1 ? Math.round(abs * 60) + ' min' : fmt(m, abs).replace('%', abs < 1.5 ? ' point' : ' points');
note = ['0', '0.0', '0 min', '0 points'].includes(size) ? 'The same as the ' + N + ' days before.' : size + (diff > 0 ? ' more' : ' less') + ' than the ' + N + ' days before.';
}
const unit = s.bar < 0 ? (m.monthly ? 'this year' : unitOf(m)) : P !== 'year' ? '' : m.sum ? 'that month' : m.unit;
return {
dataSentence: 'You slept ' + fmt(this.sets.sleep, mean(this.sets.sleep.day.slice(-7))) + ' a night this past week.',
periods: [['week', '7 days'], ['month', '30 days'], ['year', '2026']].map(([id, n]) => ({ n, on: P === id ? 'true' : 'false', off: !!m.monthly && id !== 'year', pick: () => this.setState({ period: id, bar: -1 }) })),
bigTitle: s.bar >= 0 ? m.name + ', ' + label(s.bar) : m.name, bigNumber: fmt(m, s.bar >= 0 ? v[s.bar] : total(m, v)), bigUnit: unit, bigNote: note,
ticks: (isMood ? [[rg[2], 0], [rg[1], 50], [rg[0], 100]] : [[top, 0], [top / 2, 50], [0, 100]]).map(([x, y]) => ({ n: tick(x), style: { position: 'absolute', left: 0, right: 0, top: y + '%', height: 1, background: 'var(--line)' } })),
bars, barsStyle: { position: 'absolute', inset: 0, display: 'flex', gap: P === 'month' ? 2 : 8 }, xStyle: { display: 'flex', gap: P === 'month' ? 2 : 8, marginTop: 12, marginRight: 38, fontSize: 14, lineHeight: '18px', color: 'var(--muted)' },
listOpen: s.listOpen, listButton: s.listOpen ? 'Hide the numbers' : 'Show all the numbers', toggleList: () => this.setState((p) => ({ listOpen: !p.listOpen })),
measures: ['sleep', 'steps', 'ah', 'mood', 'phone', 'pc', 'music', 'films'].map((id) => [id, this.sets[id]]).map(([id, x]) => ({ name: x.name, number: shown(x), unit: unitOf(x), on: s.metric === id ? 'true' : 'false', pick: () => this.setState({ metric: id, bar: -1 }),
style: s.metric === id ? { padding: '13px 15px', boxShadow: 'inset 0 0 0 3px var(--accent)' } : { padding: '13px 15px' } })),
groups: [
['body', 'Body', []], ['checkins', 'Check-ins', []],
['work', 'Work and study', []],
['computer', 'Phone and PC', [['Most used apps', ['Firefox', 'Claude', 'Steam']], ['Most visited sites', ['letterboxd.com', 'youtube.com', 'canvas.eur.nl']], ['Most notifications', ['WhatsApp', 'Vinted', 'Gmail']]]],
['music', 'Music', [['Most played artists', ['Paper Lanterns', 'The Window Seats', 'Slow Harbour']], ['Most played songs', ['Night Bus', 'Salt and Rain', 'Second Floor']]]],
['youtube', 'YouTube', [['Most watched channels', ['Example channel 1', 'Example channel 2', 'Example channel 3']]]],
['films', 'Films and series', [['Best films', ['Summer in Slow Motion, 5 stars', 'Night Ferry, 4.5 stars', 'The Quiet Harbour, 4 stars']]]],
['places', 'Places and travel', [['Where you were most', ['Home', 'Work', 'University']], ['Furthest from home', ['1,240 km']]]],
['social', 'Messages and searches', []], ['money', 'Money', []], ['weather', 'Weather', []], ['calendar', 'Calendar and moon', []]
].map(([id, name, tops]) => {
const list = Object.entries(this.sets).filter(([, x]) => x.group === id), open = s.groups.includes(id), lead = list[0][1];
return { name, open, expanded: open ? 'true' : 'false', lead: open ? '' : lead.name + ' ' + shown(lead), arrow: { flex: 'none', transform: open ? 'rotate(180deg)' : 'none' },
toggle: () => this.setState((p) => ({ groups: p.groups.includes(id) ? p.groups.filter((g) => g !== id) : [...p.groups, id] })),
rows: list.map(([k, x]) => ({ name: x.name, number: shown(x), unit: unitOf(x), on: s.metric === k ? 'true' : 'false',
pick: (e) => { const box = e && e.currentTarget && e.currentTarget.closest('[data-scroll]'); if (box) box.scrollTo({ top: 0, behavior: 'smooth' }); this.setState({ metric: k, bar: -1 }); },
style: { display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, width: '100%', minHeight: 48, padding: '4px 10px', border: 0, borderTop: '1px solid var(--line)', background: 'none', boxShadow: s.metric === k ? 'inset 4px 0 0 var(--accent)' : 'none', color: 'var(--ink)', font: '400 16px/1.25 var(--font-words)', textAlign: 'left', cursor: 'pointer' } })),
tops: tops.map(([title, names]) => ({ title: title + ' in 2026', names: names.join(', ') })) };
}),
isAh: s.metric === 'ah'
};
}
renderVals() {
const s = this.state, theme = this.props.theme ?? 'day', ev = theme === 'evening';
const show = (t) => ({
name: t.name, sub: t.sub, done: !!t.done, subStyle: t.late && !t.done ? { color: 'var(--late)', fontWeight: 700, fontSize: 15 } : { color: 'var(--muted)', fontSize: 15 },
nameStyle: t.done ? { textDecoration: 'line-through', color: 'var(--muted)', fontWeight: 400, display: 'block' } : { display: 'block' },
toggle: () => this.setState((p) => ({ tasks: p.tasks.map((x) => x.id === t.id ? { ...x, done: !x.done } : x) }))
});
const today = s.tasks.filter((t) => t.day === 0), later = s.tasks.filter((t) => t.day > 0).sort((a, b) => a.day - b.day);
const onPlanner = s.screen === 'planner';
const g = this.guess(s.draft, onPlanner ? s.sel - 18 : 0);
const scales = [['Mood', '1 low, 5 high'], ['Energy', '1 low, 5 high'], ['Focus', '1 low, 5 high'], ['Stress', '1 calm, 5 a lot']];
const go = (screen) => () => this.setState({ screen, message: '', draft: '', undo: null });
return {
theme, isDay: !ev, isEvening: ev, art: ev ? 'water' : 'clouds', painting: ev ? 'WATER' : 'CLOUDS',
isHome: s.screen === 'home', isPlanner: onPlanner, isData: s.screen === 'data', canAdd: s.screen === 'home' || onPlanner,
plannerArt: ev ? 'water' : 'shade', plannerPainting: ev ? 'WATER' : 'SHADE', dataArt: ev ? 'water' : 'sea', dataPainting: ev ? 'WATER' : 'SEA',
goHome: go('home'), goPlanner: go('planner'), goData: go('data'),
homeNow: s.screen === 'home' || (s.screen === 'pay' && s.from !== 'data') ? 'page' : 'false', plannerNow: onPlanner ? 'page' : 'false', dataNow: s.screen === 'data' || (s.screen === 'pay' && s.from === 'data') ? 'page' : 'false',
...this.planner(s, ev, show), ...this.data(s), ...this.ahHours(s, ev),
rootStyle: { position: 'relative', width: 412, height: Number(this.props.high ?? 892), overflow: 'hidden', display: 'flex', flexDirection: 'column' },
isPay: s.screen === 'pay', payArt: ev ? 'water' : 'market', payPainting: ev ? 'WATER' : 'MARKET',
goPay: () => this.setState((p) => ({ screen: 'pay', from: p.screen, message: '', draft: '', undo: null })), goBack: () => this.setState((p) => ({ screen: p.from || 'home' })),
sentence: ev ? 'Done for today. Nothing early tomorrow.' : 'Appie at 17:00, and dry until 21:30.',
today: today.map(show), todayEmpty: today.length > 0 && today.every((t) => t.done),
later: later.map(show), laterCount: later.filter((t) => !t.done).length, laterOpen: s.laterOpen,
arrowStyle: { transform: s.laterOpen ? 'rotate(180deg)' : 'none' },
toggleLater: () => this.setState((p) => ({ laterOpen: !p.laterOpen })),
draft: s.draft, typing: s.draft.trim().length > 0, guessName: g.name, guessWhen: g.when, message: s.draft ? '' : s.message,
placeholder: onPlanner && s.sel > 18 ? 'New for ' + this.long(s.sel) : 'New task, like: dentist Tuesday 14:00',
canUndo: !!s.undo && !s.draft, undo: () => this.setState((p) => ({ ...p.undo, undo: null, message: '' })),
type: (e) => this.setState({ draft: e.target.value, message: '', undo: null }),
add: (e) => {
e.preventDefault();
if (!s.draft.trim()) return;
this.setState((p) => ({ draft: '', undo: null, message: 'Added. It is on your dashboard too.', laterOpen: p.laterOpen || g.day > 0, sel: onPlanner ? 18 + g.day : p.sel,
tasks: [...p.tasks, { id: Date.now(), name: g.name, sub: g.when === 'today' ? '' : g.when[0].toUpperCase() + g.when.slice(1), day: g.day, at: g.at }] }));
},
checkin: s.checkin, checkinText: s.done + ' done today',
openCheckin: () => this.setState({ checkin: true, picks: {} }), closeCheckin: () => this.setState({ checkin: false }),
notReady: Object.keys(s.picks).length < 4,
saveCheckin: () => this.setState((p) => ({ checkin: false, done: p.done + 1, message: 'Check-in saved.' })),
scales: scales.map(([name, ends]) => ({ name, ends, options: [1, 2, 3, 4, 5].map((n) => ({ n, on: s.picks[name] === n ? 'true' : 'false', pick: () => this.setState((p) => ({ picks: { ...p.picks, [name]: n } })) })) }))
};
}
}
