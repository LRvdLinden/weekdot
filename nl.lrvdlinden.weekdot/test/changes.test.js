// Tests for lib/changes.js: node test/changes.test.js
const assert = require('assert');
const Changes = require('../lib/changes');
const mk = () => { const st = {}; return { settings: { get: k => st[k], set: (k, v) => { st[k] = JSON.parse(JSON.stringify(v)); }, unset: k => { delete st[k]; } } }; };
const D = (d, h=10) => new Date(Date.UTC(2026,11,d,h)).toISOString();
const ev = (base, d, title='A', extra={}) => ({ id: `${base}|${Date.parse(D(d))/1000}`, title, start: D(d), end: D(d,11), allDay:false, calendarId:'c1', calendar:'Werk', location:'', ...extra });
const sched = (events, from=1, to=31, device='iPhone', cals=['c1']) => ({ device, from: D(from,0), to: D(to,0), events, calendars: cals.map(id=>({id})) });
const now = Date.parse(D(1,0));
let h=mk(), c=new Changes(h);
// baseline
let r=c.compare(sched([ev('a',5),ev('b',6)]), now); assert.equal(r.added.length+r.changed.length+r.deleted.length,0);
// add
r=c.compare(sched([ev('a',5),ev('b',6),ev('n',7,'Nieuw')]), now); assert.equal(r.added.length,1); assert.equal(r.added[0].title,'Nieuw');
// title change
r=c.compare(sched([ev('a',5,'A2'),ev('b',6),ev('n',7,'Nieuw')]), now); assert.equal(r.changed.length,1); assert.deepEqual(r.changed[0].fields,['title']);
// move b from 6 to 8 (new id)
r=c.compare(sched([ev('a',5,'A2'),ev('b',8),ev('n',7,'Nieuw')]), now); assert.equal(r.changed.length,1); assert.ok(r.changed[0].fields.includes('start')); assert.equal(r.added.length+r.deleted.length,0);
// delete n
r=c.compare(sched([ev('a',5,'A2'),ev('b',8)]), now); assert.equal(r.deleted.length,1);
// window shift: day 5 passes (from 6), new event at day 31 enters (to 32) -> nothing
let now2=Date.parse(D(6,0));
r=c.compare(sched([ev('b',8),ev('z',31)],6,32), now2); assert.equal(r.added.length+r.changed.length+r.deleted.length,0, JSON.stringify(r));
// recurring series: occurrences r|day ; drop oldest, add new one at end -> nothing
h=mk(); c=new Changes(h);
c.compare(sched([ev('r',2),ev('r',9),ev('r',16),ev('r',23),ev('r',30)],1,31), now);
r=c.compare(sched([ev('r',9),ev('r',16),ev('r',23),ev('r',30),ev('r',37)],8,38), Date.parse(D(8,0))); assert.equal(r.added.length+r.changed.length+r.deleted.length,0, JSON.stringify(r));
// one occurrence moved 16->17
r=c.compare(sched([ev('r',9),ev('r',17),ev('r',23),ev('r',30),ev('r',37)],8,38), Date.parse(D(8,0))); assert.equal(r.changed.length,1); assert.equal(r.added.length+r.deleted.length,0);
// calendar turned on -> no adds
r=c.compare(sched([ev('r',9),ev('r',17),ev('r',23),ev('r',30),ev('r',37),ev('x',20,'X',{calendarId:'c2'})],8,38,'iPhone',['c1','c2']), Date.parse(D(8,0))); assert.equal(r.added.length,0);
// mass change (hide details) -> skipped
h=mk(); c=new Changes(h); const many=[...Array(40)].map((_,i)=>ev('m'+i,10));
c.compare(sched(many), now); r=c.compare(sched(many.map(e=>({...e,title:'Bezet'}))), now); assert.equal(r.skipped,40); assert.equal(r.changed.length,0);
// two devices: same change reported once
h=mk(); c=new Changes(h);
c.compare(sched([ev('a',5)],1,31,'iPhone'), now); c.compare(sched([ev('a',5)],1,31,'Pixel'), now);
r=c.compare(sched([ev('a',5,'B')],1,31,'iPhone'), now); assert.equal(r.changed.length,1);
r=c.compare(sched([ev('a',5,'B')],1,31,'Pixel'), now); assert.equal(r.changed.length,0);
r=c.compare(sched([],1,31,'iPhone'), now); assert.equal(r.deleted.length,1);
r=c.compare(sched([],1,31,'Pixel'), now); assert.equal(r.deleted.length,0);
// Android ids with @
h=mk(); c=new Changes(h); const ae=(d)=>({...ev('x',d), id:`77@${Date.parse(D(d))}`});
c.compare(sched([ae(5)]), now); r=c.compare(sched([ae(6)]), now); assert.equal(r.changed.length,1);
console.log('alle tests geslaagd');
