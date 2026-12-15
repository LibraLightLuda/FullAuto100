// Read the signed-in user's armory without executing downloaded HTML.
(requested => {
  if (location.origin !== 'https://lostark.game.onstove.com' || location.pathname.toLowerCase() !== '/main') return false;
  let state={progress:'대표 캐릭터 확인 중'};
  window.__faRoster=()=>state;
  const valid=s=>/^[가-힣A-Za-z0-9]{1,24}$/.test(s);
  const text=(doc,selector)=>doc.querySelector(selector)?.textContent.trim()||'';
  const path='/Profile/Character';
  async function read(name) {
    if (name && !valid(name)) throw Error();
    const controller=new AbortController();
    const timer=setTimeout(()=>controller.abort(),14000);
    try {
      const res=await fetch(path+(name?'/'+encodeURIComponent(name):''),{
        credentials:'same-origin',mode:'same-origin',cache:'no-store',signal:controller.signal
      });
      if (!res.ok || (res.url && !new URL(res.url).pathname.toLowerCase().startsWith('/profile/character'))) throw Error();
      const template=document.createElement('template');
      template.innerHTML=await res.text();
      const doc=template.content;
      const actual=text(doc,'.profile-character-info__name');
      if (!valid(actual) || (name && name.toLowerCase()!==actual.toLowerCase())) throw Error();
      return {doc,actual};
    } finally { clearTimeout(timer); }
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
    if (!job || !server || !level || !gear) throw Error();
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
    const main=await read(requested);
    const records=[parse(main)];
    const others=new Map();
    for (const el of main.doc.querySelectorAll('.profile-character-list__char button')) {
      const name=text(el,'span');
      if (!valid(name) || name.toLowerCase()===main.actual.toLowerCase()) continue;
      others.set(name,{name,server:el.closest('ul')?.previousElementSibling?.textContent.trim().replace(/^@/,'')||'',
        job:el.querySelector('img')?.getAttribute('alt')||'',level:el.textContent.match(/Lv\.(\d+)/)?.[1]||''});
    }
    const count=Number(text(main.doc,'.profile-character-count em'));
    if (count>others.size+1) throw Error();
    for (const [name,stub] of others) {
      state={progress:'원정대 확인 중  ·  '+(records.length+1)+' / '+(others.size+1)};
      try { records.push(parse(await read(name))); }
      catch { records.push({...stub,missing:true}); }
    }
    state={records,manual:!!requested,at:Date.now()};
  }
  run().catch(()=>{state={error:true};});
  return true;
})
