// Runs only in the selected profile on the official desktop site.
// Only progress, play minutes and sanitized payment rows cross into Android.
(() => {
  if (location.origin !== 'https://lostark.game.onstove.com' || location.pathname.toLowerCase() !== '/main') return false;
  if (window.__faReadStats) return true;
  let state = {progress:'플레이 시간 확인 중'};
  window.__faReadStats = () => state;
  const request = async (url, headers = {}) => {
    const abort = new AbortController();
    const timer = setTimeout(() => abort.abort(), 18000);
    try {
      const response = await fetch(url, {credentials:'include', cache:'no-store', redirect:'error', headers, signal:abort.signal});
      if (!response.ok) throw Error();
      return await response.text();
    } finally { clearTimeout(timer); }
  };
  const playTime = async () => {
    const auth = document.cookie.split(';').map(s=>s.trim()).find(s=>s.startsWith('SUAT='));
    if (!auth || !auth.slice(5)) throw Error();
    const data = JSON.parse(await request('https://api.onstove.com/game/v2.0/member/logs', {
      Authorization:'Bearer '+decodeURIComponent(auth.slice(5)), 'Content-Type':'application/json'
    }));
    const value = data.value.find(game=>game.game_name==='LOST ARK')?.play_time;
    if (!/^\d+$/.test(String(value)) || !Number.isSafeInteger(Number(value))) throw Error();
    return Number(value);
  };
  const money = /\d{1,3}(?:,\d{3})+|\d+/g;
  function amount(text, grouped) {
    const won = [...text.matchAll(/([\d,]+)\s*원/g)].map(m=>m[1]);
    const amounts = won.length ? won : (text.match(money)||[]);
    if (!amounts.length || (!grouped && amounts.length!==1)) throw Error();
    const values = amounts.map(s=>Number(s.replaceAll(',','')));
    if (values.some(n=>!Number.isSafeInteger(n))) throw Error();
    return values.reduce((a,b)=>a+b,0);
  }
  const emptyMessage = /(?:내역|결과|정보|데이터).{0,18}(?:없|존재하지 않)/;
  function parse(html,year,page) {
    // Inert template avoids fetching images and executing returned markup.
    const template = document.createElement('template');
    template.innerHTML = html;
    const doc = template.content;
    let pages = 1;
    for (const link of doc.querySelectorAll('.pagination__last,.pagination a,.pagination button')) {
      const n = link.matches('.pagination__last') ? link.getAttribute('onclick')?.match(/\d+/g)?.pop() : link.textContent.trim();
      if (/^\d+$/.test(n)) pages = Math.max(pages,Number(n));
    }
    if (!Number.isSafeInteger(pages) || pages>10000) throw Error();
    const rows = [];
    for (const tr of doc.querySelectorAll('tr')) {
      if (!tr.querySelector('td')) continue;
      const cell = name=>tr.querySelector('td.list__'+name);
      if (!cell('date') && emptyMessage.test(tr.textContent.trim())) continue;
      const date = cell('date')?.textContent.match(/(\d{4})[./-](\d{1,2})[./-](\d{1,2})(?:\s+(\d{2}:\d{2}(?::\d{2})?))?/);
      if (!date || Number(date[1])!==year) throw Error();
      const when = [date[1],date[2].padStart(2,'0'),date[3].padStart(2,'0')].join('.')+(date[4]?' '+date[4]:'');
      const group = cell('group');
      const parts = [];
      if (group) {
        group.querySelectorAll('br,li,div,p,dt,dd').forEach(el=>el.after('\n'));
        for (const part of group.textContent.split(/\n+/)) {
          if (part.trim() && !/주문|번호|일시|날짜|승인|^\s*\d{4}[.-]/.test(part)) parts.push(part.trim());
        }
      }
      const price = cell('price')?.textContent.trim() || '';
      let paid = /\d/.test(price) ? amount(price,false) : 0;
      if (!paid && group) paid = amount(parts.join('\n'),true);
      if (!paid && !/\d/.test(price) && !group) throw Error();
      const method = group ? parts.join(' + ') : cell('way')?.textContent || '';
      const names = method.replace(/복합\s*결제|결제\s*금액|결제\s*수단|금액|수단|[\d,]+\s*원?/g,' ')
        .replace(/포인트/g,'+포인트+').split(/[+/:|\n]+/).map(s=>s.replace(/[^가-힣a-zA-Z ]/g,'').replace(/\s+/g,' ').trim()).filter(Boolean);
      if (paid>0) rows.push([when,[...new Set(names)].join(' + ') || (group?'복합 결제':'기타'),paid]);
    }
    if (!rows.length && !doc.querySelector('td.list__date') &&
        (page!==1 || pages!==1 || !emptyMessage.test(doc.textContent.replace(/\s+/g,' ')))) throw Error();
    return {pages,rows};
  }
  async function read() {
    const year = new Date(Date.now()+32400000).getUTCFullYear();
    const rows = [];
    let minutes;
    try { minutes = await playTime(); }
    catch { state = {error:'플레이 시간을 확인하지 못했습니다. STOVE 로그인과 로스트아크 이용 기록을 확인해 주세요.'}; return; }
    for (let y=2017;y<=year;y++) {
      let last=1;
      const seen=new Set();
      for (let p=1;p<=last;p++) {
        state={progress:y+'년 결제 내역  ·  '+p+' / '+last+'페이지'};
        try {
          const params = new URLSearchParams({Page:p,StartDate:y+'.01.01',EndDate:y+'.12.31'});
          const html = await request('/Cash/GetChargeList?'+params);
          const page = parse(html,y,p);
          if (seen.has(html)) throw Error();
          seen.add(html);
          last = Math.max(last,page.pages);
          rows.push(...page.rows);
        } catch {
          state={error:y+'년 '+p+'페이지 결제 내역을 확인하지 못했습니다. 연결 상태와 로그인을 확인한 뒤 다시 시도해 주세요.'};
          return;
        }
      }
    }
    state={minutes,year,rows,at:Date.now()};
  }
  void read();
  return true;
})()
