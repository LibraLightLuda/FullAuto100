'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const src=fs.readFileSync(require('node:path').resolve(__dirname,'../app/src/main/assets/stats.js'),'utf8');
const site='https://lostark.game.onstove.com/Main';
const empty='<tr><td colspan="4">조회된 결제 내역이 없습니다.</td></tr>';
const row=(date,method,amount)=>'<tr><td class="list__date">'+date+'</td><td class="list__way">'+method+'</td><td class="list__price">'+amount+'</td></tr>';
const first='<table>'+row('2023.03.04','카카오페이','12,345 원')+
  '<tr><td class="list__date">2023-03-05 12:34</td><td class="list__group">복합 결제<br>주문번호 9123456<br>신용카드 9,000원<br>포인트 1,000원</td></tr></table>'+
  '<a class="pagination__last" onclick="getList(2)">마지막</a>';
const second='<table>'+row('2023.3.6','휴대폰','10,000')+row('2023.3.6','휴대폰','10,000')+'</table>';
(async()=>{
  const browser=await chromium.launch();
  try {
    const p=await browser.newPage();
    await p.route('**/*',r=>r.request().url()===site?r.fulfill({contentType:'text/html',body:'<html lang="ko"></html>'}):r.abort());
    for(const scenario of ['complete','empty','expired','broken','repeat','malformed','wrong-year','missing']) {
      await p.goto(site);
      const result=await p.evaluate(async ({scenario,src,first,second,empty})=>{
        if (scenario!=='expired') document.cookie='SUAT=fixture; Secure';
        else document.cookie='SUAT=; Max-Age=0; Secure';
        const pages=[];
        window.fetch=async (url,options)=>{
          if (url==='https://api.onstove.com/game/v2.0/member/logs') {
            return Response.json({value:[{game_name:'OTHER',play_time:100},{game_name:'LOST ARK',play_time:'508539'}]});
          }
          if (!url.startsWith('/Cash/GetChargeList?') || options.headers.Authorization) throw Error('scope');
          const q=new URL(url,location.href).searchParams;
          const y=q.get('StartDate').slice(0,4),page=q.get('Page');
          pages.push(y+'-'+page);
          if (y!=='2023' || scenario==='empty') return new Response(empty);
          if (page==='1') return new Response(first);
          if (scenario==='broken') return new Response('error',{status:503});
          if (scenario==='repeat') return new Response(first);
          if (scenario==='missing') return new Response('');
          if (scenario==='malformed') return new Response('<html>로그인</html>');
          if (scenario==='wrong-year') return new Response(second.replace('2023','2024'));
          return new Response(second);
        };
        if (!eval(src)) throw Error('location');
        for(let i=0;i<100;i++) {
          const state=window.__faReadStats();
          if (!state.progress) return {state,pages};
          await new Promise(resolve=>setTimeout(resolve,10));
        }
        throw Error('timeout');
      },{scenario,src,first,second,empty});
      const {state,pages}=result;
      if(scenario==='complete') {
        assert.deepEqual(state.rows,[['2023.03.04','카카오페이',12345],['2023.03.05 12:34','신용카드 + 포인트',10000],
          ['2023.03.06','휴대폰',10000],['2023.03.06','휴대폰',10000]]);
        assert.equal(state.minutes,508539);
        assert.equal(pages[0],'2017-1');
        assert.equal(pages.at(-1),state.year+'-1');
        assert.equal(pages.length,state.year-2017+2);
        assert.doesNotMatch(JSON.stringify(state),/9123456|fixture/);
      } else if(scenario==='empty') assert.deepEqual(state.rows,[]);
      else {
        assert.match(state.error,scenario==='expired'?/플레이 시간/:/2023년 2페이지/);
        assert.equal(state.rows,undefined);
      }
      console.log('PASS',scenario);
    }
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
