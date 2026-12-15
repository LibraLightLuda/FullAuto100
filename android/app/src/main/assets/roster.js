// The signed-in menu lists this account's characters, even when the armory
// landing page contains only a search form. Never change the site's selection.
(() => {
  if (location.origin !== 'https://lostark.game.onstove.com' || location.pathname.toLowerCase() !== '/main') return false;
  let state={progress:'로그인 계정의 캐릭터 목록 확인 중'};
  window.__faRoster=()=>state;
  const valid=s=>/^[가-힣A-Za-z0-9]{1,24}$/.test(s);
  const text=(doc,selector)=>doc.querySelector(selector)?.textContent.trim()||'';
  const path='/Profile/Character';
  const menu='/Mypage/GetExpandMyinfo';

  async function page(url) {
    const controller=new AbortController();
    const timer=setTimeout(()=>controller.abort(),14000);
    try {
      const headers=url===menu?{'X-Requested-With':'XMLHttpRequest',Accept:'text/html, */*; q=0.01'}:{};
      const res=await fetch(url,{credentials:'same-origin',mode:'same-origin',cache:'no-store',
        headers,signal:controller.signal});
      if (res.status===401 || res.status===403) throw Error('login');
      if (!res.ok) throw Error('connection');
      const final=new URL(res.url||url,location.origin);
      if (final.origin!==location.origin || /login/i.test(final.pathname)) throw Error('login');
      const html=await res.text();
      if (url===menu && /"code"\s*:\s*"?-10000/.test(html)) throw Error('login');
      const template=document.createElement('template');
      template.innerHTML=html;
      return template.content;
    } finally { clearTimeout(timer); }
  }

  const characters=new Map();
  function remember(name,info={}) {
    if (!valid(name)) return;
    const key=name.toLowerCase();
    characters.set(key,{...characters.get(key),...info,name});
  }
  function menuNames(doc) {
    for (const node of doc.querySelectorAll('[data-pcname]')) {
      remember(node.getAttribute('data-pcname').trim());
    }
    for (const link of doc.querySelectorAll('a[href]')) {
      const match=link.getAttribute('href').match(/^\/Profile\/Character\/([^/?#]+)/i);
      if (match) {
        try { remember(decodeURIComponent(match[1])); } catch { /* Ignore malformed menu links. */ }
      }
    }
  }
  async function accountNames() {
    const header=document.querySelector('#expand-myinfo,.header-myinfo');
    if (header) menuNames(header);
    let failure='empty';
    try { menuNames(await page(menu)); }
    catch (error) { failure=error.message==='login'?'login':'connection'; }
    if (characters.size) return;
    // Some sessions redirect the armory landing page to their own profile.
    const doc=await page(path);
    const name=text(doc,'.profile-character-info__name');
    if (valid(name)) remember(name);
    else if (doc.querySelector('.button--header-login')) throw Error('login');
    else throw Error(failure);
  }
  function expand(doc) {
    for (const el of doc.querySelectorAll('.profile-character-list__char button')) {
      const name=text(el,'span');
      remember(name,{
        server:el.closest('ul')?.previousElementSibling?.textContent.trim().replace(/^@/,'')||'',
        job:el.querySelector('img')?.getAttribute('alt')||'',
        level:el.textContent.match(/Lv\.(\d+)/)?.[1]||''
      });
    }
    const count=Number(text(doc,'.profile-character-count em'));
    if (count>characters.size) throw Error('incomplete');
  }
  function parse({doc,actual}) {
    const field=selector=>text(doc,selector+' > span:nth-child(2)').replace(/^Lv\.\s*/,'');
    const img=doc.querySelector('.profile-equipment__character > img')?.getAttribute('src')||'';
    const portrait=img.startsWith('https://cdn-lostark.game.onstove.com/armory/')?img:'';
    const job=doc.querySelector('.profile-character-info__img img')?.getAttribute('alt')||'';
    const server=text(doc,'.profile-character-info__server').replace(/^@/,'');
    const level=field('.level-info__item');
    const gear=field('.level-info2__expedition');
    const power=field('.level-info2__item');
    if (!job || !server || !level || !gear) throw Error('incomplete');
    const rows=[];
    const add=(key,value)=>{ if(key && value) rows.push([key,value]); };
    add('원정대 레벨',field('.level-info__expedition'));
    add('칭호',field('.game-info__title'));
    add('길드',field('.game-info__guild'));
    add('영지',text(doc,'.game-info__wisdom > span:nth-child(3)'));
    for (const li of doc.querySelectorAll('.profile-ability-basic > ul > li,.profile-ability-battle > ul > li')) {
      const spans=li.querySelectorAll(':scope > span');
      add(spans[0]?.textContent.trim(),spans[1]?.textContent.trim());
    }
    add('아크 패시브',text(doc,'.arkpassive__title .substitute'));
    for (const [key,cls] of [['진화','evolution'],['깨달음','enlightenment'],['도약','leap']]) {
      const parent=doc.querySelector('.arkpassive_'+cls);
      if (parent) add(key,[text(parent,'.point'),text(parent,'.stigma_info')].filter(Boolean).join(' · '));
    }
    for (const item of doc.querySelectorAll('.profile-ability-engrave li > span')) {
      add('각인',item.textContent.replace(/\s+/g,' ').trim());
    }
    return {name:actual,server,job,level,gear,power,portrait,rows};
  }
  async function run() {
    await accountNames();
    let expanded=false;
    const details=new Map();
    // Expanding the first usable armory page adds the rest of the roster to
    // this Map, including other servers. A level-one entry can lack a page.
    let index=0;
    for (const [key,entry] of characters) {
      state={progress:'전투력 확인 중  ·  '+(++index)+' / '+characters.size};
      const doc=await page(path+'/'+encodeURIComponent(entry.name));
      const actual=text(doc,'.profile-character-info__name');
      if (!actual && /캐릭터\s*정보가\s*(?:존재하지\s*않|없)/.test(text(doc,'.profile-attention'))) continue;
      if (!valid(actual) || actual.toLowerCase()!==key) throw Error('incomplete');
      if (!expanded) { expand(doc); expanded=true; }
      details.set(key,parse({doc,actual}));
    }
    if (!details.size) throw Error('unavailable');
    const records=Array.from(characters,([key,entry])=>details.get(key)||{...entry,missing:true});
    state={records,at:Date.now()};
  }
  run().catch(error=>{
    const code=['login','empty','unavailable','incomplete'].includes(error.message)?error.message:'connection';
    state={error:code};
  });
  return true;
})()
