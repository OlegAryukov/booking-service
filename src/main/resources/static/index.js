import { el, login, profile, action } from './common.js';
function next(me) {
  const dest = new URLSearchParams(location.search).get('next');
  location.href = ['/me', '/admin', '/mock'].includes(dest) ? dest : me.business ? '/admin' : '/me';
}
action(async () => {
  const me = await profile(false);
  if (me) next(me);
  else login(el('login'), next);
})();
