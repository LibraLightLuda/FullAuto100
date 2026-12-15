'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const source=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/roster.js'),'utf8');
const site='https://lostark.game.onstove.com';
function armory(name,others) {
  return '<span class="profile-character-info__name">'+name+'</span>'+
    '<span class="profile-character-info__server">@아만</span><div class="profile-character-info__img"><img alt="바드"></div>'+
    '<div class="level-info__item"><span>전투 레벨</span><span>Lv.70</span></div>'+
    '<div class="level-info2__expedition"><span>장착 아이템 레벨</span><span>1,793<small>.33</small></span></div>'+
    '<div class="level-info2__item"><span>전투력</span><span>1,174<small>.53</small></span></div>'+
    '<div class="profile-ability-battle"><ul><li><span>특화</span><span>675</span><div>설명</div></li></ul></div>'+
    '<h3 class="profile-character-count"><em>'+others.length+'</em></h3><strong>@아만</strong>'+
    '<ul class="profile-character-list__char">'+others.map(n=>'<li><button><img alt="바드">Lv.70<span>'+n+'</span></button></li>').join('')+'</ul>';
}
(async()=>{
  const browser=await chromium.launch();
  try {
    const p=await browser.newPage();
    for (const scenario of ['menu','other-account','fallback','expired','empty','wrong-profile','interrupted','only-low']) {
      const requests=[];
      const members=scenario==='other-account'?['캐릭터B']:['초보','캐릭터A','캐릭터C'];
      await p.unrouteAll();
      await p.route('**/*',async route=>{
        const request=route.request();
        const url=new URL(request.url());
        const fulfill=body=>route.fulfill({contentType:'text/html;charset=utf-8',body});
        if (url.origin!==site) return route.abort();
        if (url.pathname==='/Main') return fulfill('<html><div id="expand-myinfo"></div></html>');
        requests.push([request.method(),url.pathname]);
        if (url.pathname==='/Mypage/GetExpandMyinfo') {
          assert.equal(request.headers()['x-requested-with'],'XMLHttpRequest');
          if (scenario==='expired') return fulfill('{"code":-10000}');
          if (scenario==='fallback'||scenario==='empty') return fulfill('<div></div>');
          const names=scenario==='only-low'?['초보']:members.slice(0,2);
          return fulfill('<div class="character-list">'+names.map(name=>'<button data-PcName="'+name+'"></button>').join('')+'</div>');
        }
        if (url.pathname==='/Profile/Character') {
          return fulfill(scenario==='fallback'?armory('캐릭터A',members):'<input placeholder="캐릭터명을 입력해주세요.">');
        }
        const name=decodeURIComponent(url.pathname.split('/').pop());
        if (name==='초보') return fulfill('<div class="profile-attention">최신화된 캐릭터 정보가 존재하지 않습니다.</div>');
        if (scenario==='interrupted' && name==='캐릭터C') return route.abort();
        return fulfill(armory(scenario==='wrong-profile'?'다른이름':name,members));
      });
      await p.goto(site+'/Main');
      assert.equal(await p.evaluate(source),true);
      await p.waitForFunction(()=>!window.__faRoster().progress);
      const state=await p.evaluate(()=>window.__faRoster());
      assert.ok(requests.every(([method])=>method==='GET'));
      assert.equal(requests[0][1],'/Mypage/GetExpandMyinfo');
      if (['menu','other-account','fallback'].includes(scenario)) {
        assert.deepEqual(state.records.map(c=>c.name).sort(),members.slice().sort());
        const record=state.records.find(c=>!c.missing);
        assert.equal(record.gear,'1,793.33');
        assert.equal(record.power,'1,174.53');
        assert.deepEqual(record.rows,[['특화','675']]);
        if (scenario==='menu') assert.equal(state.records[0].missing,true);
      } else {
        assert.equal(state.error,{'expired':'login','empty':'empty','wrong-profile':'incomplete',
          'interrupted':'connection','only-low':'unavailable'}[scenario]);
        assert.equal(state.records,undefined);
      }
      console.log('PASS simulated account menu',scenario);
    }
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
