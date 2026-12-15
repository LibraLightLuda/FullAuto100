'use strict';
const fs = require('node:fs'), path = require('node:path');
const assert = require('node:assert/strict');
const {chromium} = require('playwright');
const read = name => fs.readFileSync(path.resolve(__dirname,name),'utf8');
const engine = read('../../outputs/stove-100.js');
const bridge = read('../app/src/main/assets/mobile.js');
const probe = read('../app/src/main/assets/probe.js');
const fixtureSource = read('../../outputs/stove100-background.test.cjs');
const fixture = fixtureSource.slice(fixtureSource.indexOf('function fixture('),fixtureSource.indexOf('async function until'));
const code = '(() => { if (!(' + bridge + ')(false)) return false;\n' + engine + '\nreturn !!window.stove100; })()';
(async()=>{
 const browser=await chromium.launch({headless:true});
 try {
  for(const opts of [{draws:29,slots:2,lower:true,milestones:true},{draws:30,done:true},{draws:29,done:true,stop:true}]) {
   const ctx=await browser.newContext({viewport:{width:390,height:560},isMobile:true,hasTouch:true});
   await ctx.route('**/*',route=>{
    const api=route.request().url().startsWith('https://api.onstove.com/');
    return route.fulfill({contentType:api?'application/json':'text/html',headers:{'access-control-allow-origin':'*'},body:api?'{}':'<meta name="viewport" content="width=device-width"><body></body>'});
   });
   const page=await ctx.newPage();
   await page.goto('https://reward.onstove.com/ko');
   assert.equal(await page.evaluate(probe),'waiting');
   await page.evaluate('('+fixture+')('+JSON.stringify(opts)+')');
   assert.equal(await page.evaluate(probe),'ready');
   await page.evaluate(()=>document.body.insertAdjacentHTML('afterbegin','<button id="auth">로그인</button>'));
   assert.equal(await page.evaluate(probe),'login');
   await page.evaluate(()=>document.getElementById('auth').remove());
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
   assert.equal(events.filter(x=>x==='draw').length,opts.done?0:1);
   assert(!events.some(x=>x.startsWith('FORBIDDEN')||x==='BLOCKED'));
   if(!opts.done){
    assert.equal(events.filter(x=>x==='slot:pull').length,2);
    assert(events.indexOf('a:claim:response')>=0 && events.indexOf('a:claim:response')<events.indexOf('b:visit'));
    assert(events.includes('banner2:visit') && events.includes('survey:visit'));
    assert.match(state.details,/누적 보상  2\/2/);
   }
   await ctx.close();
  }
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
   assert.equal(await prizePage.evaluate(enabled?code.replace(')(false)) return false;',')(true)) return false;'):code),true);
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
  console.log('PASS mobile bridge');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
