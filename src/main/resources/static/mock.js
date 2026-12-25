import { el, node, action, api, profile } from './common.js';
const url = '/api/admin/integration';
const statusLabels = { SENT: 'Доставлено', PENDING: 'В очереди', FAILED: 'Ошибка' };

async function load() {
  const data = await api(url);
  el('mode').value = data.mockMode;
  el('credential').textContent = data.integrationKey;
  el('receipts').textContent = 'Уникальных событий у приёмника · ' + data.received;
  const log = el('log');
  log.replaceChildren();
  if (!data.deliveries.length) {
    const empty = node('p', 'Событий пока нет.');
    empty.className = 'empty';
    log.append(empty);
  }
  for (const event of data.deliveries) {
    const row = node('article');
    row.className = 'record';
    const status = node('span', statusLabels[event.status] || event.status);
    status.className = 'badge ' + event.status.toLowerCase();
    const booking = node('p', 'Бронь ' + event.bookingId + ' · версия ' + event.revision);
    const attempts = node('p', 'Попыток: ' + event.attempts + (event.lastError ? ' · ' + event.lastError : ''));
    row.append(node('strong', event.eventType), booking, attempts, status);
    log.append(row);
  }
}
el('mode').onchange = action(async () => {
  await api(url, 'PUT', { mode: el('mode').value });
  await load();
});
el('refresh').onclick = action(load);
action(async () => {
  if (await profile()) await load();
})();
