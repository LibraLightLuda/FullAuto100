'use strict';
const fs = require('node:fs'), path = require('node:path');
const assert = require('node:assert/strict');
const {chromium} = require('playwright');
const read = name => fs.readFileSync(path.resolve(__dirname,name),'utf8');
const engine = read('../../outputs/stove-100.js');
const bridge = read('../app/src/main/assets/mobile.js');
const identity = read('../app/src/main/assets/identity.js');
const probeSource = read('../app/src/main/assets/probe.js');
const probe = '(' + probeSource + ')(' + identity + ')';
const detailedProbe = '(' + probeSource + ')(' + identity + ',true)';
const mockMember = async (page, memberNo) => page.evaluate(memberNo => {
  let root = document.getElementById('__nuxt');
  if (!root) {
    root = document.createElement('div');
    root.id = '__nuxt';
    document.body.append(root);
  }
  const state = {'$s@seed-next/nuxt-auth___auth':{member:{memberNo}}};
  root.__vue_app__ = {config:{globalProperties:{$nuxt:{payload:{state}}}}};
},memberNo);
const fixtureSource = read('../../outputs/stove100-background.test.cjs');
const fixture = fixtureSource.slice(fixtureSource.indexOf('function fixture('),fixtureSource.indexOf('async function until'));
const buildCode = (expected, prize=false) =>
  '(() => { if (!(' + bridge + ')(' + prize + ',' + identity + ',' + JSON.stringify(expected) +
  ')) return false;\n' + engine + '\nreturn !!window.stove100; })()';
const code = buildCode('1001');

async function checkAccounts(browser) {
  const profiles = [];
  const members = ['101','202','101','303'];
  try {
    for (const member of members) {
      const ctx = await browser.newContext({viewport:{width:390,height:560},isMobile:true});
      profiles.push(ctx);
      await ctx.route('**/*',route=>{
        const api=route.request().url().startsWith('https://api.onstove.com/');
        return route.fulfill({contentType:api?'application/json':'text/html',headers:{'access-control-allow-origin':'*'},body:api?'{}':'<body></body>'});
      });
      const page = await ctx.newPage();
      await page.goto('https://reward.onstove.com/ko');
      await page.evaluate(id=>{
        document.cookie='mockUser='+id+'; Secure; Path=/';
        localStorage.setItem('mockUser',id);
      },member);
      await page.close();
    }
    const started = new Set();
    const running = [];
    // All distinct account sessions launch before awaiting any completion.
    for (const [index,ctx] of profiles.entries()) {
      const page = await ctx.newPage();
      await page.goto('https://reward.onstove.com/ko');
      const [member,cookie] = await page.evaluate(()=>[localStorage.getItem('mockUser'),document.cookie]);
      assert.equal(member,members[index]);
      assert.equal(cookie,'mockUser='+member);
      await page.evaluate('('+fixture+')({done:true,draws:29,slots:2,slotPercent:true,unclaimed:true})');
      await mockMember(page,member);
      assert.equal(await page.evaluate(probe),'ready.'+member);
      assert.equal(await page.evaluate(buildCode('999')),false);
      if (started.has(member)) {
        assert.deepEqual(await page.evaluate(()=>window.audit),[]);
        await page.close();
        continue;
      }
      started.add(member);
      running.push({page,member,ctx});
    }
    await Promise.all(running.map(async ({page,member})=>assert.equal(await page.evaluate(buildCode(member)),true)));
    const draws=await Promise.all(running.map(async ({page,member,ctx})=>{
      let ack=0, snapshot;
      const deadline=Date.now()+45000;
      do {
        await page.waitForTimeout(150);
        snapshot=await page.evaluate('window.__stove100Background.snapshot('+ack+')');
        if (snapshot.request>ack) {
          for (const child of ctx.pages()) if(child!==page) await child.close();
          ack=snapshot.request;
        }
      } while (snapshot.status==='running' && Date.now()<deadline);
      assert.equal(snapshot.status,'complete',JSON.stringify(snapshot));
      const actions=await page.evaluate(()=>window.audit.map(event=>event.name));
      assert.equal(actions.filter(x=>x==='draw').length,1);
      assert.equal(actions.filter(x=>x==='a:claim').length,1);
      assert.equal(actions.filter(x=>x==='a:visit').length,0);
      assert.equal(actions.filter(x=>x==='slot:pull').length,2);
      assert(actions.indexOf('a:claim:response')<actions.indexOf('slot:open'));
      await page.close();
      return member;
    }));
    assert.deepEqual(draws,['101','202','303']);
    console.log('PASS: four isolated browser sessions, three parallel distinct member runs',draws);
  } finally {
    for (const ctx of profiles) await ctx.close();
  }
}

(async()=>{
 const browser=await chromium.launch({headless:true});
 try {
 for(const opts of [{draws:27,slots:2,lower:true,milestones:true,balanceChange:true},{draws:30,done:true},{draws:29,done:true,stop:true}]) {
   const ctx=await browser.newContext({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
   await ctx.route('**/*',route=>{
    const api=route.request().url().startsWith('https://api.onstove.com/');
    return route.fulfill({contentType:api?'application/json':'text/html',headers:{'access-control-allow-origin':'*'},body:api?'{}':'<meta name="viewport" content="width=device-width"><body></body>'});
   });
   const page=await ctx.newPage();
   await page.goto('https://reward.onstove.com/ko');
   assert.equal(await page.evaluate(probe),'waiting');
   await page.evaluate('('+fixture+')('+JSON.stringify(opts)+')');
   assert.equal(await page.evaluate(probe),'unknown');
   await mockMember(page,1001);
   assert.equal(await page.evaluate(probe),'ready.1001');
   assert.deepEqual(await page.evaluate(detailedProbe),{member:'1001',balance:9999});
   await page.evaluate(()=>document.body.insertAdjacentHTML('beforeend',
      '<span class="whitespace-nowrap block overflow-ellipsis" id="other-balance">1</span>'));
   assert.deepEqual(await page.evaluate(detailedProbe),{member:'1001',balance:9999});
   await page.evaluate(()=>document.getElementById('other-balance').remove());
   await page.evaluate(()=>document.querySelector('nav + span').textContent='0');
   assert.deepEqual(await page.evaluate(detailedProbe),{member:'1001',balance:0});
   await page.evaluate(()=>document.querySelector('nav + span').textContent='9,999');
   await page.evaluate(()=>document.body.insertAdjacentHTML('afterbegin','<button id="auth">로그인</button>'));
   assert.equal(await page.evaluate(probe),'login');
   await page.evaluate(()=>document.getElementById('auth').remove());
   if(opts.balanceChange) await page.evaluate(()=>{
     const samples = [0,0.9999];
     let draws=0;
     document.addEventListener('click',event=>{
       if(event.target.id!=='draw100') return;
       const sample=samples[draws++] ?? 0.5;
       Math.random=()=>sample;
     },true);
   });
   assert.equal(await page.evaluate(code),true);
   assert.equal(await page.evaluate(code),false);
   if(opts.stop) await page.evaluate(()=>stove100.stop());
   let ack=0, state;
   const limit=Date.now()+45000;
   do {
    await page.waitForTimeout(180);
    state=await page.evaluate('window.__stove100Background?.snapshot('+ack+')');
    if(state.request>ack){
      for(const child of ctx.pages()) if(child!==page) await child.close();
      ack=state.request;
    }
   } while(state.status==='running' && Date.now()<limit);
   const events=await page.evaluate(()=>window.audit.map(x=>x.name));
   console.log(state,events);
   assert.equal(state.status,opts.stop?'stopped':'complete');
   assert.equal(events.filter(x=>x==='draw').length,opts.done?0:30-opts.draws);
   assert(!events.some(x=>x.startsWith('FORBIDDEN')||x==='BLOCKED'));
   if(!opts.done){
    assert.equal(events.filter(x=>x==='slot:pull').length,2);
    assert(events.indexOf('a:claim:response')>=0 && events.indexOf('a:claim:response')<events.indexOf('b:visit'));
    assert(events.includes('banner2:visit') && events.includes('survey:visit'));
    assert.match(state.details,/누적 보상  2\/2/);
    assert.equal(state.balance,9699);
    const draws=await page.evaluate(()=>window.audit.filter(x=>x.name==='draw').map(x=>x.at));
    assert(draws[1]-draws[0]>=3390);
    assert(draws[2]-draws[1]>=4590);
   }
   await ctx.close();
  }
  const completedPage=await browser.newPage({viewport:{width:390,height:560},isMobile:true});
  await completedPage.route('**/*',route=>route.fulfill({contentType:'text/html',body:'<body></body>'}));
  await completedPage.goto('https://reward.onstove.com/ko');
  await completedPage.evaluate('('+fixture+')({done:true,draws:30,slots:2,slotPercent:true})');
  await completedPage.evaluate(()=>document.getElementById('mission-widget-1').remove());
  await mockMember(completedPage,'1001');
  assert.equal(await completedPage.evaluate(code),true);
  await completedPage.waitForFunction(()=>!window.stove100.running,null,{timeout:30000});
  const completed=await completedPage.evaluate(()=>({
    status:stove100.status, slots:stove100.slots, audit:window.audit.map(e=>e.name)
  }));
  assert.equal(completed.status,'complete',JSON.stringify(completed));
  assert.equal(completed.slots.completed,2);
  assert.equal(completed.audit.filter(e=>e==='slot:pull').length,2);
  await completedPage.close();
  console.log('PASS: 100% reached, daily cards hidden, both slot tickets consumed');

  const prizeSource=read('../../outputs/stove100-prize.test.cjs');
  const prizeFixture=prizeSource.slice(prizeSource.indexOf('function fixture('),prizeSource.indexOf('(async()=>{'));
  for(const enabled of [false,true]){
   const prizePage=await browser.newPage({viewport:{width:390,height:560},isMobile:true});
   let requests=0;
   await prizePage.route('**/*',route=>{
    const api=route.request().url().startsWith('https://api.onstove.com/');
    if(api) requests++;
    return route.fulfill({contentType:api?'application/json':'text/html',headers:{'access-control-allow-origin':'*'},body:api?'{}':'<meta name="viewport" content="width=device-width"><body></body>'});
   });
   await prizePage.goto('https://reward.onstove.com/ko');
   await prizePage.evaluate('('+prizeFixture+')({})');
   await prizePage.evaluate(()=>delete window.__stove100Background);
   await mockMember(prizePage,'1001');
   assert.equal(await prizePage.evaluate(buildCode('1001',enabled)),true);
   let ack=0, state;
   const end=Date.now()+30000;
   do {
    await prizePage.waitForTimeout(180);
    state=await prizePage.evaluate('window.__stove100Background?.snapshot('+ack+')');
    ack=state.request;
   } while(state.status==='running' && Date.now()<end);
   console.log('prize',enabled,state);
   assert.equal(requests,enabled?1:0);
   assert.equal(state.status,'complete');
   assert.equal(await prizePage.evaluate(()=>stove100.prizeEntry.confirmed),enabled);
   await prizePage.close();
  }
  const page=await browser.newPage();
  assert.equal(await page.evaluate(probe),'outside');
  assert.equal(await page.evaluate(code),false);
  const switched = await browser.newPage();
  await switched.route('**/*',route=>route.fulfill({contentType:'text/html',body:'<button>받기</button>'}));
  await switched.goto('https://reward.onstove.com/ko');
  await mockMember(switched,'1001');
  assert.equal(await switched.evaluate('('+bridge+')(false,'+identity+',"1001")'),true);
  await mockMember(switched,'2002');
  const outcome = await switched.evaluate(async()=>{
    const button = document.querySelector('button');
    let clicks = 0;
    button.onclick = ()=>clicks++;
    try { await window.__stove100Background.click(button); }
    catch { return {blocked:true,clicks}; }
    return {blocked:false,clicks};
  });
  assert.deepEqual(outcome,{blocked:true,clicks:0});
  await switched.close();
  console.log('PASS: account change prevented a queued claim');
  await checkAccounts(browser);
  console.log('PASS mobile bridge');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
