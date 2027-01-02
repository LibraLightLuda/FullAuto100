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
const buildCode = (expected, prize=false, batch=null) =>
  '(() => { if (!(' + bridge + ')(' + prize + ',' + identity + ',' + JSON.stringify(expected) +
  ',' + JSON.stringify(batch) + ')) return false;\n' + engine + '\nreturn !!window.stove100; })()';
const code = buildCode('1001');

async function finishRun(page, timeout=45000, observe=()=>{}) {
  let ack=0, tapAck=0, accepted=false, snapshot;
  const end=Date.now()+timeout;
  do {
    const result=await page.evaluate(({ack,tapAck,accepted})=>({
      snapshot:window.__stove100Background.snapshot(ack,tapAck,accepted),
      scale:devicePixelRatio*(visualViewport?.scale || 1)
    }),{ack,tapAck,accepted});
    snapshot=result.snapshot;
    if (!snapshot) throw Error('The mobile bridge lost the verified session.');
    observe(snapshot);
    if (snapshot.request>ack) {
      for (const child of page.context().pages()) if (child!==page) await child.close();
      ack=snapshot.request;
    }
    if (snapshot.tap?.id>tapAck) {
      const {id,x,y}=snapshot.tap;
      await page.touchscreen.tap(x/result.scale,y/result.scale);
      tapAck=id;
      accepted=true;
    }
    if (snapshot.status==='running') await page.waitForTimeout(80);
  } while (snapshot.status==='running' && Date.now()<end);
  return snapshot;
}

async function checkNewMissions(browser) {
  const page=await browser.newPage({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
  await page.route('**/*',route=>route.fulfill({contentType:'text/html',body:'<meta name="viewport" content="width=device-width"><body></body>'}));
  await page.goto('https://reward.onstove.com/ko');
  await page.evaluate('('+fixture+')({done:true,draws:30,slots:0})');
  await mockMember(page,'1001');
  const names=['슉슉용병단 방문하기','무한의 슈팅 방문하기','용사단 키우기 방문하기',
    '전자오락수호대 방문하기','드드드드릴 방문하기','킹덤로얄매치 방문하기',
    '라운지 챌린지 참여하기','스토어 온라인 게임관 방문하기','스토브 메인 방문하기',
    '새 시즌 주말 산책','새 컬렉션 둘러보기'];
  const unknownSuffix=Date.now().toString(36);
  names[9]+=' '+unknownSuffix;
  names[10]+=' '+unknownSuffix;
  await page.evaluate(names=>{
    window.steps=[];
    const list=document.getElementById('mission-widget-1');
    const newWidget=document.createElement('section');
    newWidget.id='new-season-events';
    list.after(newWidget);
    function addCard(name,index) {
      const box=document.createElement('div');
      box.className='stds-box';
      box.innerHTML=index>=9
        ? '<p><span>완료 시</span> <strong>100 플레이크</strong></p><h5></h5><img><div class="stds-box"><span role="button"><span>미션</span> <span>하기</span></span></div>'
        : '<span>완료 시 100 플레이크</span><p class="text-xl"></p><img><button>미션하기</button>';
      box.querySelector(index>=9?'h5':'p').textContent=name;
      if (index===1) box.querySelector('button').outerHTML='<a role="button">미션하기</a>';
      const button=box.querySelector('button,a,[role="button"]');
      function claim() {
        box.querySelector('img').setAttribute('src','/new-icon.png');
        // React-style rerender replaces the action after the new mission starts.
        const target=index>=9?document.createElement('button'):button;
        if (target!==button) button.replaceWith(target);
        target.textContent='받기';
        target.onclick=()=>{
          window.steps.push('claim:'+index);
          target.textContent='받기 완료';
          if (index===7) addCard(names[8],8);
          if (index===9) addCard(names[10],10);
        };
      }
      if (index===4) button.textContent='받기 완료';
      else if (index===3) claim();
      else button.onclick=()=>{
        window.steps.push('visit:'+index);
        if (index===6) window.addEventListener('focus',claim,{once:true});
        else claim();
      };
      (index>=9?newWidget:list).append(box);
    }
    names.slice(0,8).forEach(addCard);
    addCard(names[9],9);
    newWidget.insertAdjacentHTML('beforeend','<div class="stds-box"><h5>일반 사이트 메뉴</h5><button id="unrelated-action">미션하기</button></div>');
    document.getElementById('unrelated-action').onclick=()=>window.steps.push('unrelated');
  },names);
  assert.equal(await page.evaluate(code),true);
  const state=await finishRun(page);
  const steps=await page.evaluate(()=>window.steps);
  assert.equal(state.status,'complete',JSON.stringify({state,steps}));
  for(const index of names.keys()) {
    assert.equal(steps.filter(x=>x==='visit:'+index).length,[3,4].includes(index)?0:1,names[index]);
    assert.equal(steps.filter(x=>x==='claim:'+index).length,index===4?0:1,names[index]);
  }
  assert(!steps.includes('unrelated'), 'unrelated action outside a mission widget must not be clicked');
  console.log('PASS: mobile missions with unfamiliar names, nested controls, replaced buttons, late cards and unclaimed rewards');
  await page.close();
}

async function checkScheduledMissions(browser) {
  const page=await browser.newPage({viewport:{width:390,height:560},deviceScaleFactor:2,isMobile:true,hasTouch:true});
  await page.route('**/*',route=>route.fulfill({contentType:'text/html',
    body:'<meta name="viewport" content="width=device-width"><body></body>'}));
  await page.goto('https://reward.onstove.com/ko');
  await page.evaluate('('+fixture+')({done:true,draws:30,slots:0})');
  await mockMember(page,'1001');
  await page.evaluate(()=>{
    window.hit=[];
    const list=document.getElementById('mission-widget-1');
    for (let index=0;index<11;index++) {
      const card=document.createElement('div');
      card.className='stds-box';
      card.innerHTML='<p class="text-xl">모의 미션 '+index+'</p><button>미션하기</button>';
      const button=card.querySelector('button');
      button.addEventListener('click',event=>{
        const claim=button.textContent==='받기';
        window.hit.push({index,claim,trusted:event.isTrusted,touch:event.sourceCapabilities?.firesTouchEvents});
        button.textContent=claim?'받기 완료':'받기';
      });
      list.append(card);
    }
  });
  const amounts=[2,5,3,1];
  let remaining=11;
  let initialDone;
  for (const [index,amount] of amounts.entries()) {
    const slices=amounts.length-index;
    await page.evaluate(sample=>{
      delete window.__stove100Background;
      Math.random=()=>sample;
    },(amount-0.5)/(remaining-slices+1));
    const batch={kind:'missions',slices,deadline:Date.now()+60000};
    assert.equal(await page.evaluate(buildCode('1001',false,batch)),true);
    const stages=new Set();
    const state=await finishRun(page,45000,snapshot=>stages.add(snapshot.stage.split(' · ')[0]));
    assert.equal(state.status,'complete',JSON.stringify(state));
    assert.deepEqual(state.omissions,[],'missions scheduled for later must not be reported as omissions');
    assert(stages.has('미션 참여') && stages.has('보상 받기'),[...stages].join(', '));
    const progress=state.summary.match(/^전체 (\d+)\/(\d+)개 · 이번 (\d+)\/(\d+)개 · 목표 (\d+)→(\d+)개$/);
    assert(progress,state.summary);
    const [done,total,doneHere,target,start,goal]=progress.slice(1).map(Number);
    initialDone ??= start;
    assert.equal(total,initialDone+11);
    assert.equal(start,initialDone+11-remaining);
    assert.equal(goal,start+amount);
    assert.equal(done,goal);
    assert.equal(doneHere,amount);
    assert.equal(target,amount);
    const result=await page.evaluate(()=>({attempts:stove100.missionsAttempted,path:location.pathname,hits:window.hit}));
    assert.equal(result.attempts,amount);
    assert.equal(result.path,'/ko','a mission slice never switches to roulette');
    remaining-=amount;
    assert.equal(result.hits.length,(11-remaining)*2);
    assert(result.hits.every(hit=>hit.trusted && hit.touch),'the host must send trusted touchscreen input');
    assert.equal(new Set(result.hits.filter(hit=>hit.claim).map(hit=>hit.index)).size,11-remaining);
  }
  console.log('PASS: 11 missions across 2/5/3/1 scheduled visits with trusted touchscreen input');
  await page.close();
}

async function checkScheduledDraws(browser) {
  const page=await browser.newPage({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
  await page.route('**/*',route=>route.fulfill({contentType:'text/html',
    body:'<meta name="viewport" content="width=device-width"><body></body>'}));
  await page.goto('https://reward.onstove.com/ko');
  await page.evaluate('('+fixture+')({done:true,draws:29})');
  await mockMember(page,'1001');
  const batch={kind:'draws',slices:1,deadline:Date.now()+60000};
  assert.equal(await page.evaluate(buildCode('1001',false,batch)),true);
  const stages=new Set();
  const state=await finishRun(page,45000,snapshot=>stages.add(snapshot.stage));
  assert.equal(state.status,'complete',JSON.stringify(state));
  assert.equal(state.summary,'전체 30/30회 · 이번 1/1회 · 목표 29→30회');
  assert(stages.has('룰렛 돌리기 준비') && stages.has('룰렛 결과 확인'),[...stages].join(', '));
  await page.close();
  console.log('PASS: scheduled roulette exposes daily progress, batch range and live stage');
}

async function checkAccounts(browser) {
  const profiles = [];
  const members = ['101','202','101','303'];
  try {
    for (const member of members) {
      const ctx = await browser.newContext({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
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
    const draws=await Promise.all(running.map(async ({page,member})=>{
      const snapshot=await finishRun(page);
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
  await checkNewMissions(browser);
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
   const state=await finishRun(page);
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
  const completedPage=await browser.newPage({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
  await completedPage.route('**/*',route=>route.fulfill({contentType:'text/html',body:'<body></body>'}));
  await completedPage.goto('https://reward.onstove.com/ko');
  await completedPage.evaluate('('+fixture+')({done:true,draws:30,slots:2,slotPercent:true})');
  await completedPage.evaluate(()=>document.getElementById('mission-widget-1').remove());
  await mockMember(completedPage,'1001');
  assert.equal(await completedPage.evaluate(code),true);
  await finishRun(completedPage);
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
  for(const {enabled,poor,missing} of [{enabled:false},{enabled:true},{enabled:true,poor:true},{enabled:false,missing:true}]){
   const prizePage=await browser.newPage({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
   let requests=0;
   await prizePage.route('**/*',route=>{
    const api=route.request().url().startsWith('https://api.onstove.com/');
    if(api) requests++;
    return route.fulfill({contentType:api?'application/json':'text/html',headers:{'access-control-allow-origin':'*'},body:api?'{}':'<meta name="viewport" content="width=device-width"><body></body>'});
   });
   await prizePage.goto('https://reward.onstove.com/ko');
   await prizePage.evaluate('('+prizeFixture+')('+JSON.stringify({poor})+')');
   if (missing) await prizePage.evaluate(()=>{
     const section=document.querySelector('main section');
     section.insertAdjacentHTML('beforeend',
       '<div class="stds-box"><h3>신규 상점 둘러보기</h3><button disabled>미션하기</button></div>'+
       '<div class="stds-box"><h3>스토브 앱 로그인하기</h3><button>미션하기</button></div>'+
       '<div class="stds-box"><h3>주간 미니게임 참여</h3><button disabled>받기</button></div>');
   });
   await prizePage.evaluate(()=>delete window.__stove100Background);
   await mockMember(prizePage,'1001');
   assert.equal(await prizePage.evaluate(buildCode('1001',enabled)),true);
   const state=await finishRun(prizePage);
   console.log('prize',enabled,state);
   assert.equal(requests,enabled&&!poor?1:0);
   assert.equal(state.status,missing?'partial':'complete',JSON.stringify(state));
   assert.deepEqual(state.omissions,missing?['신규 상점 둘러보기']:[]);
   assert(!/경품응모하기|미니게임|앱로그인/.test(state.details));
   assert.equal(await prizePage.evaluate(()=>stove100.prizeEntry.confirmed),!!(enabled&&!poor));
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
  await checkScheduledMissions(browser);
  await checkScheduledDraws(browser);
  await checkAccounts(browser);
  console.log('PASS mobile bridge');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
