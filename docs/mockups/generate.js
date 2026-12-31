process.chdir(__dirname);
const fs=require('fs'),{chromium}=require('playwright');
const ic=(n,s='')=>`<i class="ms" style="${s}">${n}</i>`;
const css=`
@import url(node_modules/@fontsource/roboto/400.css);@import url(node_modules/@fontsource/roboto/500.css);@import url(node_modules/material-symbols/rounded.css);
*{box-sizing:border-box;margin:0}body{font-family:Roboto;background:#e9ecf0;padding:36px;width:max-content;color:#1a1c1e}
.row{display:flex;gap:32px}.cap{font-size:19px;font-weight:500;margin:0 0 14px 6px}
.ph{width:412px;height:915px;border-radius:46px;overflow:hidden;position:relative;border:9px solid #111;box-sizing:content-box;background:#f7f9fc}
.ms{font-family:'Material Symbols Rounded';font-style:normal;font-size:24px;line-height:1;font-feature-settings:'liga';display:inline-block;white-space:nowrap}
.cam{position:absolute;top:13px;left:195px;width:22px;height:22px;border-radius:50%;background:#000;z-index:3}
.sb{height:48px;padding:0 24px;display:flex;justify-content:space-between;align-items:center;font-size:14px;font-weight:500}.sb .ms{font-size:17px;margin-left:3px}
.nav{position:absolute;bottom:9px;left:146px;width:120px;height:4px;border-radius:2px;background:currentColor;opacity:.75}
.lock{background:linear-gradient(#16324f,#3f6f97 55%,#b9d0e0 56%,#5d87a8);color:#fff}
.clk{font-size:104px;line-height:1;text-align:center;margin-top:62px}.date{text-align:center;font-size:18px;margin:10px 0 40px}
.n{background:#eef3fa;color:#1a1c1e;margin:0 14px 6px;border-radius:24px;padding:16px;display:flex;gap:14px;align-items:center}
.n .b{width:40px;height:40px;border-radius:50%;display:grid;place-items:center;color:#fff;flex:none}
.n small{font-size:12.5px;color:#50565d;display:block;margin-bottom:3px}.n b{font-weight:500;font-size:19px;display:block}.n span{font-size:14.5px;color:#43474e}
.pad{padding:8px 22px}h1{font-weight:400;font-size:28px;margin:14px 0 18px}p{font-size:16px;line-height:1.5;margin-bottom:14px}
.card{background:#e6edf6;border-radius:22px;padding:18px;margin-bottom:14px}.card h3{font-weight:500;font-size:20px;margin-bottom:4px}.card p{margin:0;font-size:15px;color:#43474e}
.btn{background:#0b5a8f;color:#fff;border-radius:34px;height:64px;display:flex;align-items:center;justify-content:center;gap:10px;font-size:18px;font-weight:500;margin-bottom:12px}
.btn.o{background:none;color:#0b5a8f;border:1.5px solid #73777f}
.li{display:flex;align-items:center;gap:16px;padding:15px 2px;border-bottom:1px solid #d8dde3;font-size:16.5px}.li div{flex:1}.li small{display:block;color:#50565d;font-size:14px;margin-top:2px}
.chips{display:flex;flex-wrap:wrap;gap:8px;margin:8px 0 22px}.chips span{border:1px solid #73777f;border-radius:10px;padding:11px 0;width:55px;text-align:center;font-size:15px}.chips .on{background:#c5e0f7;border-color:#c5e0f7;font-weight:500}
.lab{font-size:14px;font-weight:500;color:#0b5a8f}.f{border:1px solid #73777f;border-radius:6px;padding:10px 14px;font-size:17px;margin-bottom:16px}.f small{display:block;font-size:12px;color:#50565d;margin-bottom:3px}
.bot{position:absolute;bottom:26px;left:22px;right:22px}`;
const sb=t=>`<div class="cam"></div><div class="sb"><span>${t}</span><span>${ic('signal_cellular_alt')}${ic('battery_5_bar')}</span></div>`;
const n=(c,i,t,s='')=>`<div class="n"><div class="b" style="background:${c}">${ic(i)}</div><div><small>LineupWatch</small><b>${t}</b>${s?`<span>${s}</span>`:''}</div></div>`;
const wrap=(cap,cls,h)=>`<div><div class="cap">${cap}</div><div class="ph ${cls}">${h}<div class="nav"></div></div></div>`;
const lock=(cap,t,ns)=>wrap(cap,'lock',sb('')+`<div class="clk">${t}</div><div class="date">Sat, Jan 9</div>${ns}`);
const app=(cap,t,h)=>wrap(cap,'',sb(t)+`<div class="pad">${h}</div>`);
const blue='#0b5a8f',red='#b3261e',org='#b04a00',gr='#5b6168';
const locks=[
lock('1. No new changes','9:57',n(gr,'check','No new changes','Last checked 9:57')),
lock('2. Calendar changed','9:57',n(org,'event_upcoming','Calendar changed, 9:56','Last checked 9:57')),
lock('2 + 3. Changed, then lost connection','9:59',n(org,'event_upcoming','Calendar changed, 9:56','Last 2 connections failed<br>Last checked 9:57')),
lock('3. Connection failure','9:56',n(red,'cloud_off','Last 2 connections failed','Last checked 9:30')),
lock('4. Login failed','9:56',n(red,'key_off','Login failed, open app','Last checked 9:30')),
lock('5. Paused','9:57',n(gr,'pause','Paused until tomorrow','Tap to make changes'))];
const li=(i,a,b,e)=>`<div class="li">${ic(i,'color:#0b5a8f')}<div>${a}<small>${b}</small></div>${ic(e,'color:#50565d')}</div>`;
const chips=(a,on)=>`<div class="chips">${a.map(x=>`<span class="${on.includes(x)?'on':''}">${x}</span>`).join('')}</div>`;
const mins=[':00',':01',':05',':10',':15',':20',':25',':29',':30',':35',':40',':45',':50',':54',':55',':56',':57',':58',':59'];
const D=['Mon','Tue','Wed','Thu','Fri','Sat','Sun'];
const apps=[
app('6. Disclaimer','5:40',`<h1>Before you start</h1><p>Tick every box to continue.</p>${['LineupWatch can miss changes or stop working without warning','Checking my calendar is still my responsibility','If “Last checked” is old, or there’s no notification, I’ll check the calendar myself','Using WhatsApp empowers American billionaire oligarchs','Signal is free, private, and Open Source'].map(t=>`<div style="display:flex;gap:14px;align-items:center;min-height:62px">${ic('check_box')}<span style="flex:1;font-size:16px;line-height:1.35">${t}</span></div>`).join('')}`+`<div class="bot"><div class="btn">Continue</div><div class="btn o">Install Signal</div></div>`),
app('7. Portal login','5:41',`<h1>Staff portal login</h1><div class="f"><small>Username</small>instructor</div><div class="f"><small>Password</small>••••••••••</div><p style="color:#43474e">Stored encrypted on this phone and sent only to the staff portal.</p>`+`<div class="bot"><div class="btn">Log in</div></div>`),
app('8. Setup guide','5:43',`<h1>Show on lock screen</h1><p>Steps for your Pixel 8a</p>${li('notifications','Allow notifications','Done','check_circle')}${li('alarm','Allow alarms','Needed to check on time','check_circle')}${li('battery_full','Unrestricted battery','Tap to open settings','chevron_right')}${li('lock','Show on lock screen','Tap to open settings','chevron_right')}`+`<div class="bot"><p>Last step: send a test, lock the phone, then press the side button.</p><div class="btn">Send test notification</div></div>`),
app('9. Home','9:57',`<h1>LineupWatch</h1><div class="card"><h3>Checking is on</h3><p>No new changes, last checked 9:57</p><p>Next check 9:58</p></div><div class="btn" style="height:92px;font-size:21px">${ic('pause')}Pause all day</div><div class="btn o">${ic('open_in_new')}Open calendar</div>${li('schedule','Schedule','Every day, 7 am to 4 pm','chevron_right')}${li('notifications','Notification setup','Guide and test','chevron_right')}${li('person','Portal login','Logged in','chevron_right')}${li('receipt_long','Log','See why the app shows this status','chevron_right')}`),
app('10. Schedule','9:58',`<h1>Schedule</h1><div class="lab">Days</div>${chips(D,D)}<div class="lab">Hours</div><div style="display:flex;gap:12px;margin-top:10px"><div class="f" style="flex:1"><small>From</small>7:00 am</div><div class="f" style="flex:1"><small>To</small>4:00 pm</div></div><div class="lab">Minutes of each hour</div>${chips(mins,[':00',':01',':29',':30',':54',':55',':56',':57',':58',':59'])}`+`<div class="bot"><div class="btn o">Reset to defaults</div></div>`)];
const ent=(t,a,b,c,i)=>`<div class="li">${ic(i,'color:'+c)}<div>${t} &nbsp;${a}<small>${b}</small></div>${ic('chevron_right','color:#50565d')}</div>`;
const kv=(a,b)=>`<div style="display:flex;font-size:14.5px;padding:4px 0"><span style="width:92px;color:#50565d">${a}</span><span style="flex:1;word-break:break-all">${b}</span></div>`;
const logs=[
app('11. Log','9:59',`<h1>Log</h1><div class="lab">Current status comes from</div>${ent('9:56','Calendar changed','200 OK, 0.8 s',org,'event_upcoming')}${ent('9:59','Connection failed','Timed out after 15 s',red,'cloud_off')}<div class="lab" style="margin-top:22px">All checks</div>${ent('9:59','Connection failed','Timed out after 15 s',red,'cloud_off')}${ent('9:58','Connection failed','No network',red,'cloud_off')}${ent('9:57','No new changes','200 OK, 0.7 s',gr,'check')}${ent('9:56','Calendar changed','200 OK, 0.8 s',org,'event_upcoming')}${ent('9:55','No new changes','200 OK, 0.9 s',gr,'check')}<div class="bot"><div class="btn">${ic('download')}Download log</div></div>`),
app('12. One check','9:59',`<h1>Check at 9:56</h1><div class="lab">Result</div>${kv('Status','Calendar changed')}${kv('Why','1 entry added')}<div class="lab" style="margin-top:14px">Request</div>${kv('POST','api.mtnhub.io')}${kv('Sent','9:56:23')}${kv('Token','[removed]')}<div class="lab" style="margin-top:14px">Response</div>${kv('Code','200 OK')}${kv('Time','0.8 s')}${kv('Size','14 KB')}<div class="lab" style="margin:14px 0 8px">Response received</div><div style="border:1px solid #73777f;border-radius:10px;padding:14px;background:#fff;font-size:14.5px"><div style="font-weight:500;margin-bottom:8px">Daily calendar, Jan 9</div><div style="background:#fde7d3;padding:9px;border-radius:5px">10:00 &nbsp;Example lesson</div><div style="color:#50565d;margin-top:10px">Simplified view</div></div><div class="bot"><div class="btn o">View source</div></div>`)];
(async()=>{const b=await chromium.launch(),p=await b.newPage({deviceScaleFactor:2,viewport:{width:2900,height:1060}});
for(const [f,a] of [['lock-screens',locks],['app-screens',apps],['log-screens',logs]]){fs.writeFileSync(f+'.html',`<meta charset=utf8><style>${css}</style><div class=row>${a.join('')}</div>`);
await p.goto('file://'+__dirname+'/'+f+'.html');await p.evaluate(()=>document.fonts.ready);await p.locator('body').screenshot({path:f+'.png'});fs.unlinkSync(f+'.html');}
await b.close()})()
