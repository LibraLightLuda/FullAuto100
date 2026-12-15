(() => {
  if (location.origin !== 'https://reward.onstove.com' || !/^\/ko\/?$/.test(location.pathname)) return 'outside';
  const visible = el => el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden';
  if ([...document.querySelectorAll('button,a,[role=button]')].some(el =>
    visible(el) && /^(?:스토브|STOVE)?로그인(?:하기)?$/i.test(el.innerText?.replace(/\s/g,'')))) return 'login';
  const balance = [...document.querySelectorAll('span.whitespace-nowrap.block.overflow-ellipsis')]
    .some(el => visible(el) && /^[\d,]+$/.test(el.innerText.trim()));
  return balance && /데일리\s*미션/.test(document.body.innerText) ? 'ready' : 'waiting';
})()
