import json, os
P = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'project')
CSS, CLOUDS, WATER, FIELD, WALK, CROW = ('/_blob/' + x for x in (
    'ff8dc3f0673e166235b9f72f855e6bd2', '35fbf6cd795667a36781284815a0b356', 'caa8cd88421937dd4d631008ec0613fd',
    '0100c61e1ec6ee709cfc2007035203c5', '1876f53c22b0efabe0469d11a82e0fc4', '0bb7e8f050acbbc5efae6d64301b1ef4'))
SHADE, SEA = '/_blob/a655a14a59b32dfabdabf26e776689ad', '/_blob/7b8bf3a9a7aab0df0180a04f9d5b3f23'
HERE = os.path.dirname(os.path.abspath(__file__))
read = lambda f: open(os.path.join(HERE, f), encoding='utf8').read()
W, H = 412, 892

def page(title, body, props, script):
    props = {**props, '$preview': {'width': W, 'height': H}}
    return f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
<link rel="stylesheet" href="{CSS}">
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Archivo:wdth,wght@62..125,400..900&family=Arimo:wght@400..700&display=swap">
<style>body{{margin:0}}</style>
</helmet>
{body}
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{json.dumps(props).replace("'", "&#39;")}'>
{script}
</script>
</body>
</html>
'''

GEAR = 'M19.14 12.94c.04-.3.06-.61.06-.94s-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96a7 7 0 0 0-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.47.47 0 0 0-.47.41l-.36 2.54a7.4 7.4 0 0 0-1.62.94l-2.39-.96a.48.48 0 0 0-.59.22L2.74 8.87a.47.47 0 0 0 .12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54a7 7 0 0 0 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.48.48 0 0 0-.12-.61l-2.01-1.58zM12 15.6a3.6 3.6 0 1 1 0-7.2 3.6 3.6 0 0 1 0 7.2z'

def row(lst):
    return f'''<sc-for list="{{{{ {lst} }}}}" as="t" hint-placeholder-count="3">
<li class="pt-row" style="padding: 9px 0">
<label style="display: flex; align-items: center; gap: 12px; width: 100%; min-height: 44px; cursor: pointer">
<input class="pt-tick" type="checkbox" checked="{{{{ t.done }}}}" onChange="{{{{ t.toggle }}}}">
<span style="flex: 1; min-width: 0"><b style="{{{{ t.nameStyle }}}}">{{{{ t.name }}}}</b><sc-if value="{{{{ t.sub }}}}" hint-placeholder-val="{{{{ true }}}}"><span style="{{{{ t.subStyle }}}}">{{{{ t.sub }}}}</span></sc-if></span>
</label>
</li>
</sc-for>'''

MAIN = f'''<div class="pt-page" data-theme="{{{{ theme }}}}" style="{{{{ rootStyle }}}}">
<div data-scroll="" style="flex: 1; min-height: 0; overflow-y: auto; scrollbar-width: none">
<sc-if value="{{{{ isHome }}}}" hint-placeholder-val="{{{{ true }}}}">
<header class="pt-scene" data-art="{{{{ art }}}}" style="height: 208px">
<img class="pt-art" src="{{{{ painting }}}}" alt="">
<div class="pt-head" style="left: 18px; top: 40px; right: 18px">
<h1 class="pt-title"><svg class="pt-letters" viewBox="0 0 186 48" width="186" height="48" fill="currentColor" role="img" aria-label="Friday" style="color: var(--title-ink)"><text x="0" y="46" font-size="62" textLength="186" lengthAdjust="spacingAndGlyphs">FRIDAY</text></svg></h1>
<p class="pt-sentence" style="margin-top: 10px; max-width: 250px; font-size: 23px; line-height: 1.12; color: var(--title-ink)">{{{{ sentence }}}}</p>
</div>
<button class="pt-button is-icon" type="button" aria-label="Settings" style="position: absolute; right: 16px; top: 40px; width: 44px; min-height: 44px"><svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="{GEAR}"/></svg></button>
<img src="{WALK}" alt="" style="position: absolute; right: 26px; bottom: 23px; width: 128px; height: 66px; filter: drop-shadow(4px 4px 3px #0004)">
</header>
<main style="position: relative; z-index: 1; margin-top: -26px; padding: 0 14px 22px; display: flex; flex-direction: column; gap: 14px">

<sc-if value="{{{{ isDay }}}}" hint-placeholder-val="{{{{ true }}}}">
<section class="pt-tile is-ah">
<h2 class="pt-tile-title" style="margin-bottom: 6px">Next: Appie, 17:00 to 21:30</h2>
<span class="pt-number" style="font-size: 58px">16:35 <small style="font-size: 17px; font-weight: 700">leave home</small></span>
<p style="margin: 8px 0 0; font-size: 16px">Dry on the way there. Rain around 21:30.</p>
</section>
</sc-if>
<sc-if value="{{{{ isEvening }}}}" hint-placeholder-val="{{{{ false }}}}">
<section class="pt-tile">
<h2 class="pt-tile-title" style="margin-bottom: 6px">Next: Film night, tomorrow</h2>
<span class="pt-number" style="font-size: 58px">20:00 <small style="font-size: 17px">until 23:00</small></span>
<p class="pt-note" style="margin-top: 8px">First thing on Sunday: Appie at 08:00.</p>
</section>
</sc-if>

<section class="pt-tile" style="padding-bottom: 8px">
<h2 class="pt-tile-title">Today</h2>
<ul class="pt-rows">
{row('today')}
</ul>
<sc-if value="{{{{ todayEmpty }}}}" hint-placeholder-val="{{{{ false }}}}"><p class="pt-note" style="padding: 10px 0 12px; border-top: 1px solid var(--line)">Nothing left for today.</p></sc-if>
</section>

<section class="pt-tile" style="padding-top: 8px; padding-bottom: 8px">
<button type="button" aria-expanded="{{{{ laterOpen }}}}" onClick="{{{{ toggleLater }}}}" style="display: flex; align-items: center; justify-content: space-between; width: 100%; min-height: 44px; padding: 0; border: 0; background: none; color: var(--ink); font: 700 1.1rem/1.2 var(--font-words); text-align: left; cursor: pointer"><span>Tomorrow and later</span><span style="display: flex; align-items: center; gap: 8px; color: var(--muted); font-weight: 400; font-size: 16px">{{{{ laterCount }}}}<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.6" aria-hidden="true" style="{{{{ arrowStyle }}}}"><path d="M6 9l6 6 6-6"/></svg></span></button>
<sc-if value="{{{{ laterOpen }}}}" hint-placeholder-val="{{{{ false }}}}"><ul class="pt-rows">
{row('later')}
</ul></sc-if>
</section>

<div style="display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 3fr); gap: 12px">
<button type="button" class="pt-tile" onClick="{{{{ openCheckin }}}}" style="display: flex; align-items: center; justify-content: space-between; gap: 6px; padding: 14px 10px 14px 16px"><span><b style="display: block">Check-in</b><span style="color: var(--muted); font-size: 15px">{{{{ checkinText }}}}</span></span><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.6" aria-hidden="true" style="flex: none"><path d="M9 6l6 6-6 6"/></svg></button>
<button type="button" class="pt-tile is-ah" onClick="{{{{ goPay }}}}" style="display: flex; align-items: center; justify-content: space-between; gap: 6px; padding: 8px 10px 8px 16px"><span><span class="pt-number" style="font-size: 36px">{{{{ payGross }}}}</span><span style="display: block; margin-top: 2px; font-size: 15px">AH pay, 11 January</span></span><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.6" aria-hidden="true" style="flex: none"><path d="M9 6l6 6-6 6"/></svg></button>
</div>
</main>
</sc-if>
@@SCREENS@@
</div>

<div style="position: relative; z-index: 2; flex: none; padding: 12px 14px 14px; background: linear-gradient(var(--dock-top), var(--dock-bottom)); box-shadow: inset 0 1px #fff5, 0 -6px 18px #0005">
<sc-if value="{{{{ canAdd }}}}" hint-placeholder-val="{{{{ true }}}}"><form onSubmit="{{{{ add }}}}" style="margin: 0 0 8px">
<sc-if value="{{{{ message }}}}" hint-placeholder-val="{{{{ false }}}}"><p role="status" style="margin: 0 2px 10px; color: var(--on-dock); font-size: 16px">{{{{ message }}}} <sc-if value="{{{{ canUndo }}}}" hint-placeholder-val="{{{{ false }}}}"><button type="button" onClick="{{{{ undo }}}}" style="min-height: 44px; margin: -12px 0; padding: 0 10px; border: 0; background: none; color: var(--on-dock); font: 700 16px/1 var(--font-words); text-decoration: underline; cursor: pointer">Undo</button></sc-if></p></sc-if>
<sc-if value="{{{{ typing }}}}" hint-placeholder-val="{{{{ false }}}}"><p style="margin: 0 2px 10px; color: var(--on-dock); font-size: 16px"><b>{{{{ guessName }}}}</b>, {{{{ guessWhen }}}}</p></sc-if>
<div style="display: flex; gap: 10px">
<input class="pt-field" type="text" aria-label="New task" placeholder="{{{{ placeholder }}}}" value="{{{{ draft }}}}" onChange="{{{{ type }}}}" style="flex: 1; min-width: 0; min-height: 50px">
<button class="pt-button is-main" type="submit" style="min-height: 47px; padding: 0 18px; font-size: 16px">Add</button>
</div>
</form></sc-if>
<nav class="pt-dock" aria-label="Screens" style="height: 48px; padding: 0; background: none; box-shadow: none">
<button type="button" aria-current="{{{{ homeNow }}}}" onClick="{{{{ goHome }}}}" style="flex-direction: row; gap: 8px; min-height: 46px; font-size: 16px"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round" aria-hidden="true" style="width: 22px; height: 22px"><path d="M4 11l8-7 8 7v9h-5v-6H9v6H4z"/></svg>Today</button>
<button type="button" aria-current="{{{{ plannerNow }}}}" onClick="{{{{ goPlanner }}}}" style="flex-direction: row; gap: 8px; min-height: 46px; font-size: 16px"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round" aria-hidden="true" style="width: 22px; height: 22px"><path d="M4 6h16v14H4zM4 10.5h16M8 3v5M16 3v5"/></svg>Planner</button>
<button type="button" aria-current="{{{{ dataNow }}}}" onClick="{{{{ goData }}}}" style="flex-direction: row; gap: 8px; min-height: 46px; font-size: 16px"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round" aria-hidden="true" style="width: 22px; height: 22px"><path d="M5 20v-8M12 20V5M19 20v-11"/></svg>Data</button>
</nav>
</div>

<sc-if value="{{{{ checkin }}}}" hint-placeholder-val="{{{{ false }}}}">
<div style="position: absolute; inset: 0; z-index: 5; display: flex; align-items: flex-end; padding: 12px; box-sizing: border-box; background: var(--backdrop)">
<section class="pt-popup" role="dialog" aria-label="Check-in" style="width: 100%">
<div class="pt-popup-head"><h2>How are you right now?</h2><button class="pt-button" type="button" onClick="{{{{ closeCheckin }}}}" style="min-height: 44px">Close</button></div>
<div class="pt-popup-body" style="display: flex; flex-direction: column; gap: 16px">
<sc-for list="{{{{ scales }}}}" as="s" hint-placeholder-count="4">
<div role="group" aria-label="{{{{ s.name }}}}">
<div style="display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 7px"><b>{{{{ s.name }}}}</b><span style="color: var(--muted); font-size: 15px">{{{{ s.ends }}}}</span></div>
<div class="pt-tabs" style="display: grid; grid-template-columns: repeat(5, minmax(0, 1fr))">
<sc-for list="{{{{ s.options }}}}" as="o" hint-placeholder-count="5"><button type="button" aria-pressed="{{{{ o.on }}}}" onClick="{{{{ o.pick }}}}" style="min-height: 48px; font-size: 17px">{{{{ o.n }}}}</button></sc-for>
</div>
</div>
</sc-for>
<label><span class="pt-field-label">Note, if you want</span><input class="pt-field" type="text" style="min-height: 48px"></label>
<button class="pt-button is-main" type="button" disabled="{{{{ notReady }}}}" onClick="{{{{ saveCheckin }}}}" style="min-height: 50px; font-size: 16px">Save check-in</button>
</div>
</section>
</div>
</sc-if>
</div>'''

JS = read('app.js').strip()
for k, v in {'WATER': WATER, 'CLOUDS': CLOUDS, 'SHADE': SHADE, 'SEA': SEA, 'MARKET': '/_blob/608b25962b1b2a1e617ef45aef3de433'}.items(): JS = JS.replace(f"'{k}'", f"'{v}'")
MAIN = MAIN.replace('@@SCREENS@@', (read('planner.html') + read('pay.html')).replace('WALK', WALK).replace('ROWS', row('dayTasks')))
MAIN = MAIN[:-len('</div>')] + read('sheet.html') + '</div>'

EMPTY = 'class Component extends DCLogic {\nrenderVals() { return {}; }\n}'
def imp(attrs):
    return f'<div style="width: {W}px; height: {H}px"><dc-import name="Main" {attrs} hint-size="{W}px,{H}px"></dc-import></div>'

HOME = f'''<div class="pt-page" data-theme="day" style="position: relative; width: {W}px; height: {H}px; overflow: hidden">
<img src="{FIELD}" alt="" style="position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover">
<div style="position: relative; height: 100%; box-sizing: border-box; padding: 48px 16px 40px; display: flex; flex-direction: column; gap: 26px">
<h1 style="position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%)">Home screen</h1>

<section aria-label="Notification" class="pt-tile" style="border-radius: 22px; padding: 14px 16px">
<div style="display: flex; gap: 12px">
<span style="flex: none; display: grid; place-items: center; width: 40px; height: 40px; border-radius: 50%; overflow: hidden; position: relative"><img src="{CLOUDS}" alt="" style="position: absolute; left: -62px; top: -30px; width: 190px"><img src="{CROW}" alt="" style="position: relative; width: 30px"></span>
<div class="pt-row-main"><b>Time for a check-in</b><span>Four taps: mood, energy, focus and stress.</span>
<div style="margin-top: 10px"><a class="pt-button" href="Checkin.dc.html" style="min-height: 44px">Fill in</a></div></div>
</div>
</section>

<div style="flex: 1"></div>

<section aria-label="Widget" class="pt-tile" style="border-radius: 22px; padding: 0">
<div class="pt-tile is-ah" style="border: 0; border-radius: 0; box-shadow: none; padding: 14px 18px 13px; display: flex; align-items: flex-end; justify-content: space-between; gap: 12px">
<div><h2 class="pt-tile-title" style="margin-bottom: 5px">Next: Appie, 17:00</h2><span class="pt-number" style="font-size: 50px">16:35 <small style="font-size: 16px; font-weight: 700">leave home</small></span></div>
<span style="font-size: 16px; text-align: right">Dry</span>
</div>
<ul class="pt-rows" style="padding: 0 18px">
<li class="pt-row" style="border-top: 0"><input class="pt-tick" type="checkbox" aria-label="Logbook week 7 is done"><div class="pt-row-main"><b>Logbook week 7</b><span class="pt-late">4 days late</span></div></li>
<li class="pt-row"><input class="pt-tick" type="checkbox" aria-label="Reading assignment chapter 5 is done"><div class="pt-row-main"><b>Reading assignment chapter 5</b><span>Hand in before 23:59</span></div></li>
</ul>
<div style="display: flex; gap: 10px; padding: 6px 18px 18px"><a class="pt-button is-main" href="Typing.dc.html" style="flex: 1; min-height: 46px; color: var(--on-paint)">New task</a><a class="pt-button" href="Main.dc.html" style="flex: 1; min-height: 46px">Open</a></div>
</section>

<a href="Main.dc.html" aria-label="Open Dashboard" style="align-self: flex-start; display: flex; flex-direction: column; align-items: center; gap: 7px; width: 88px; color: #1a2410; text-decoration: none; font: 700 15px/1 var(--font-words); text-shadow: 0 0 6px #fff7cf, 0 0 3px #fff7cf">
<span style="display: grid; place-items: center; width: 62px; height: 62px; border-radius: 19px; overflow: hidden; position: relative; box-shadow: 0 3px 8px #0007"><img src="{CLOUDS}" alt="" style="position: absolute; left: -96px; top: -46px; width: 290px"><img src="{CROW}" alt="" style="position: relative; width: 48px"></span>Dashboard</a>
</div>
</div>'''

out = {
 'Main.dc.html': page('The app', MAIN, {'theme': {'editor': 'enum', 'options': ['day', 'evening'], 'default': 'day'}, 'draft': {'editor': None, 'default': ''}, 'checkin': {'editor': None, 'default': False}, 'screen': {'editor': 'enum', 'options': ['home', 'planner', 'data', 'pay'], 'default': 'home'}, 'month': {'editor': None, 'default': False}, 'event': {'editor': None, 'default': ''}, 'day': {'editor': None, 'default': 18}, 'metric': {'editor': None, 'default': 'sleep'}, 'period': {'editor': None, 'default': 'week'}, 'groups': {'editor': None, 'default': ''}, 'high': {'editor': None, 'default': 892}}, JS),
 'Typing.dc.html': page('Adding a task', imp('draft="dentist Tuesday 14:00"'), {}, EMPTY),
 'Checkin.dc.html': page('Check-in', imp('checkin="{{ true }}"'), {}, EMPTY),
 'Evening.dc.html': page('Evening', imp('theme="evening"'), {}, EMPTY),
 'Planner.dc.html': page('Planner', imp('screen="planner"'), {}, EMPTY),
 'PlannerMonth.dc.html': page('Planner, month', imp('screen="planner" month="{{ true }}" day="{{ 20 }}"'), {}, EMPTY),
 'Appointment.dc.html': page('Appointment', imp('screen="planner" event="gym18"'), {}, EMPTY),
 'Data.dc.html': page('Data', imp('screen="data"'), {}, EMPTY),
 'DataAh.dc.html': page('AH hours', imp('screen="data" metric="ah" period="month"'), {}, EMPTY),
 'Pay.dc.html': page('AH pay', imp('screen="pay"'), {}, EMPTY),
 'PayAll.dc.html': page('AH pay, the whole page', imp('screen="pay" high="{{ 2300 }}"').replace('892px', '2300px'), {}, EMPTY).replace('"height": 892', '"height": 2300'),
 'DataAll.dc.html': page('All the data', imp('screen="data" groups="work,places" high="{{ 2500 }}"').replace('892px', '2500px'), {}, EMPTY).replace('"height": 892', '"height": 2500'),
 'DataMonth.dc.html': page('Data, 30 days', imp('screen="data" metric="steps" period="month" theme="evening"'), {}, EMPTY),
 'Home.dc.html': page('Home screen', HOME, {}, EMPTY),
}
for f, s in out.items(): open(os.path.join(P, f), 'w', encoding='utf8', newline='\n').write(s)
names = {'Main.dc.html': 'Today', 'Typing.dc.html': 'Adding a task', 'Checkin.dc.html': 'Check-in', 'Evening.dc.html': 'Evening, all done', 'Home.dc.html': 'Widget, notification and icon',
 'Planner.dc.html': 'Planner', 'PlannerMonth.dc.html': 'Planner, whole month', 'Appointment.dc.html': 'Tapped an appointment', 'Data.dc.html': 'Data', 'DataMonth.dc.html': 'Data, 30 days, evening', 'Pay.dc.html': 'AH pay', 'PayAll.dc.html': 'AH pay, the whole page', 'DataAh.dc.html': 'AH hours in the chart', 'DataAll.dc.html': 'All the data, the whole page'}
canvas = {'v': 3, 'createdOnFiles': {'v': 1, 'at': '2026-12-18T18:00:00Z'}, 'title': 'New phone app', 'launch': {'view': 'canvas'}, 'pages': [],
 'boards': {f: {'x': i % 5 * (W + 80), 'y': i // 5 * (H + 120), 'w': W, 'h': {'DataAll.dc.html': 2500, 'PayAll.dc.html': 2300}.get(f, H), 'title': n, 'is_interactive': True} for i, (f, n) in enumerate(names.items())},
 'order': list(names), 'notes': {},
 'designSystems': [{'title': 'Painted', 'namespace': 'painted', 'artifact': 'https://claude.ai/artifact/4gZNJoWhSCQfSLAKwZ6Quo', 'version': '1797460613-93cf', 'copiedAt': '2026-12-18T18:00:00Z'}]}
json.dump(canvas, open(os.path.join(P, 'canvas.json'), 'w', encoding='utf8'), indent=1)
print({f: len(s) for f, s in out.items()})
