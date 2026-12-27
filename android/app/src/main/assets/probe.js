((identity, detailed) => {
  if (location.origin !== 'https://reward.onstove.com' || !/^\/ko\/?$/.test(location.pathname)) return 'outside';
  if (document.hidden) return 'hidden';
  const visible = el => el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden';
  if (/로그인\s*후\s*확인하세요/.test(document.body.innerText) ||
      [...document.querySelectorAll('button,a,[role=button]')].some(el =>
        visible(el) && /^(?:스토브|STOVE)?로그인(?:하기)?$/i.test(el.innerText?.replace(/\s/g,'')))) return 'login';
  const label = [...document.querySelectorAll('span.whitespace-nowrap.block.overflow-ellipsis')]
    .find(el => visible(el) && /^(?:\d+|\d{1,3}(?:,\d{3})+)$/.test(el.innerText.trim()));
  const balance = label ? Number(label.innerText.trim().replace(/,/g,'')) : null;
  if (!Number.isSafeInteger(balance) || !/데일리\s*미션/.test(document.body.innerText)) return 'waiting';
  const member = identity();
  if (!member) return 'unknown';
  return detailed ? {member, balance} : 'ready.' + member;
})
