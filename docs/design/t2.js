const C=require('./render.js'),ok=(n,x)=>console.log(x?'ok  ':'FAIL',n);
let c=new C({}),v=()=>c.renderVals();
const type=t=>{v().type({target:{value:t}})},add=()=>v().add({preventDefault(){}});
v().goPlanner();ok('planner opens',v().isPlanner&&!v().isHome);
v().days[5].pick();ok('pick Saturday',v().dayTitle==='Saturday 19 December'&&v().placeholder==='New for Saturday 19 December');
type('buy popcorn');ok('lands on chosen day',v().guessWhen==='tomorrow');add();ok('task on Saturday',v().dayTasks.some(t=>t.name==='Buy popcorn'));
type('dentist Tuesday 14:00');add();ok('jumps to Tuesday, on timeline',v().dayTitle.startsWith('Tuesday 22')&&v().events[0].name==='Dentist'&&v().events[0].line==='14:00 to 15:00');
v().events[0].open();ok('sheet',v().eventOpen&&v().openOwn);v().moves.find(m=>m.n==='Wed 23').pick();ok('moved',!v().eventOpen&&v().noDayTasks&&v().events.length===0&&v().canUndo);
v().undo();ok('undo',v().events.length===1);
v().events[0].open();v().remove();ok('deleted',v().events.length===0);v().undo();
v().weekForward();ok('week forward',v().rangeName==='28 Dec to 3 Jan'&&v().noForward);
for(let i=0;i<4;i++)v().weekBack();ok('week back stops',v().rangeName==='30 Nov to 6 Dec'&&v().noBack);
v().toggleMonth();ok('month 35 days',v().days.length===35);v().days.forEach(d=>{d.pick();v()});ok('every day opens',true);
c=new C({screen:'planner'});v().events.find(e=>e.name==='Appie').open();ok('Appie is fixed',v().openFixed&&!v().openOwn);
v().closeEvent();v().goHome();ok('back home',v().isHome&&!v().eventOpen);type('dentist Tuesday 14:00');add();ok('home list',v().later.some(t=>t.name==='Dentist'));
v().goData();ok('data, no input',v().isData&&!v().canAdd);
for(const p of [0,1,2]){v().periods[p].pick();for(const i of v().measures.keys()){v().measures[i].pick();const x=v();const all=JSON.stringify(x.bars.map(b=>b.value))+x.bigNumber+x.bigNote;const over=x.bars.some(b=>parseFloat(b.style.height)>100&&typeof b.style.height==='string');if(/NaN|undefined|Infinity/.test(all)||over||x.bars.length!==[7,30,12][p])ok('chart '+p+i,false);x.bars[2].pick();if(v().bigNumber!==v().bars[2].value)ok('tap bar',false);v().bars[2].pick();console.log(['7d ','30d','yr '][p],x.bigTitle,x.bigNumber,x.bigUnit,'|',x.bigNote,'|',x.ticks.map(t=>t.n).join(' '))}}
