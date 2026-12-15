'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const source=fs.readFileSync(require('node:path').join(__dirname,'../app/src/main/assets/roster.js'),'utf8').trim();
const site='https://lostark.game.onstove.com';
const list=['별빛연주','봄바람','초보'];
const makeProfile=name=>'<span class="profile-character-info__name">'+name+'</span>'+
  '<span class="profile-character-info__server">@아만</span><div class="profile-character-info__img"><img alt="바드"></div>'+
  '<div class="level-info__item"><span>전투 레벨</span><span>Lv.70</span></div>'+
  '<div class="level-info2__expedition"><span>장착 아이템 레벨</span><span>1,793<small>.33</small></span></div>'+
  '<div class="level-info2__item"><span>전투력</span><span>1,174<small>.53</small></span></div>'+
  '<div class="profile-equipment__character"><img src="https://cdn-lostark.game.onstove.com/armory/2/test.jpg?v=123"></div>'+
  '<div class="profile-ability-battle"><ul><li><span>특화</span><span>675</span><div>설명</div></li></ul></div>'+
  '<h3 class="profile-character-count"><em>3</em></h3><strong>@아만</strong><ul class="profile-character-list__char">'+
  list.map(n=>'<li><button><img alt="바드">Lv.70<span>'+n+'</span></button></li>').join('')+'</ul>';

(async()=>{
  const browser=await chromium.launch();
  try {
    const page=await browser.newPage();
    let scenario;
    const requests=[];
    await page.route('**/*',route=>{
      const url=new URL(route.request().url());
      if (url.origin!==site) return route.abort();
      if (url.pathname==='/Main') return route.fulfill({contentType:'text/html',body:'<html></html>'});
      const requested=decodeURIComponent(url.pathname.split('/').pop());
      requests.push(requested);
      let body=makeProfile(requested==='Character'?'별빛연주':requested);
      if (requested==='초보') body='최신화된 캐릭터 정보가 존재하지 않습니다.';
      if (scenario==='missing') body='대표 캐릭터가 없습니다.';
      if (scenario==='wrong') body=makeProfile('다른이름');
      return route.fulfill({contentType:'text/html;charset=utf-8',body});
    });
    for (scenario of ['auto','manual','missing','wrong','invalid']) {
      await page.goto(site+'/Main');
      requests.length=0;
      const name={auto:'',manual:'봄바람',missing:'',wrong:'별빛연주',invalid:'../Cash'}[scenario];
      assert.equal(await page.evaluate(source+'('+JSON.stringify(name)+')'),true);
      await page.waitForFunction(()=>!window.__faRoster().progress);
      const state=await page.evaluate(()=>window.__faRoster());
      if (scenario==='auto'||scenario==='manual') {
        assert.equal(state.records.length,3);
        assert.equal(state.manual,!!name);
        assert.equal(state.records[0].name,name||'별빛연주');
        assert.equal(state.records[0].gear,'1,793.33');
        assert.equal(state.records[0].power,'1,174.53');
        assert.deepEqual(state.records[0].rows,[['특화','675']]);
        assert.equal(state.records[2].missing,true);
        assert.equal(requests.length,3);
      } else assert.equal(state.error,true);
      if (scenario==='invalid') assert.equal(requests.length,0);
      console.log('PASS roster',scenario);
    }
  } finally {await browser.close();}
})().catch(error=>{console.error(error); process.exitCode=1;});
