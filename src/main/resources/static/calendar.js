import { el, action, command, login, profile } from './common.js';
import { planner } from './planner.js';
const plan = planner(location.pathname.split('/').pop());
function signedIn() {
  el('login').replaceChildren();
  el('submitPublic').hidden = false;
}
el('reserve').onsubmit = action(() => el('quote').click());
el('submitPublic').onclick = action(async () => {
  if (plan.amount === null) throw Error('Сначала рассчитайте стоимость аренды');
  await command(plan.url + '/bookings', 'POST', { interval: plan.interval(), expectedAmount: plan.amount });
  location.href = '/me';
});
action(async () => {
  await plan.load();
  if (await profile(false)) signedIn();
  else login(el('login'), signedIn);
})();
