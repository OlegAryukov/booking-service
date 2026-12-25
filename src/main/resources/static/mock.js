import { el, node, action, api, profile } from './common.js';
const url = '/api/admin/integration';
async function load() {
  const data = await api(url);
  el('mode').value = data.mockMode;
  el('credential').textContent = data.integrationKey;
  el('receipts').textContent = 'Уникальных событий у приёмника · ' + data.received;
  el('log').replaceChildren(
    ...data.deliveries.map((e) =>
      node(
        'p',
        [e.eventType, 'бронь ' + e.bookingId, 'версия ' + e.revision, e.status, 'попыток ' + e.attempts, e.lastError]
          .filter(Boolean).join(' · '),
      ),
    ),
  );
}
el('mode').onchange = action(async () => {
  await api(url, 'PUT', { mode: el('mode').value });
  await load();
});
el('refresh').onclick = action(load);
action(async () => {
  if (await profile()) await load();
})();
