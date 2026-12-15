// Read only the signed-in shop member number. Never serialize the session.
() => {
  if (location.origin !== 'https://reward.onstove.com' || !/^\/ko(?:\/event|\/)?$/.test(location.pathname)) return '';
  const state = document.querySelector('#__nuxt')?.__vue_app__?.config?.globalProperties?.$nuxt?.payload?.state;
  const id = state?.['$s@seed-next/nuxt-auth___auth']?.member?.memberNo;
  if (typeof id === 'number' && !Number.isSafeInteger(id)) return '';
  return /^[1-9]\d{0,19}$/.test(String(id)) ? String(id) : '';
}
