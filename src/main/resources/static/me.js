import { el, node, button, action, api, profile, command, money, statuses, message } from './common.js';

function dateTime(booking) {
  const day = new Intl.DateTimeFormat('ru-RU', { weekday: 'short', day: 'numeric', month: 'long', timeZone: 'UTC' })
    .format(new Date(booking.starts.slice(0, 10) + 'T12:00:00Z'));
  return day + ' · ' + booking.starts.slice(11, 16) + '–' + booking.ends.slice(11, 16) + ' · Москва';
}

async function load() {
  const history = await api('/api/me/bookings');
  const box = el('history');
  box.replaceChildren();
  box.className = 'history-list';
  if (!history.length) {
    const empty = node('p', 'Бронирований пока нет. Для аренды откройте ссылку студии.');
    empty.className = 'panel empty';
    box.append(empty);
  }
  for (const { booking: b, businessName, roomName } of history) {
    const card = node('article');
    card.className = 'panel history-card';
    const details = node('div');
    const status = node('span', statuses[b.status]);
    status.className = 'badge ' + b.status.toLowerCase();
    const date = node('p', dateTime(b));
    date.className = 'muted';
    details.append(status, node('h2', businessName + ' · ' + roomName), date);
    const controls = node('div');
    controls.className = 'record-actions';
    controls.append(node('strong', money(b.amount)));
    if (b.status !== 'CANCELLED' && new Date(b.starts + '+03:00') > new Date()) {
      const cancel = button('Отменить бронь', async () => {
        if (!confirm('Отменить бронь и освободить время?')) return;
        await command('/api/bookings/' + b.id + '/cancel', 'POST', { revision: b.revision });
        await load();
        message('Бронь отменена');
      });
      cancel.className = 'danger';
      controls.append(cancel);
    }
    card.append(details, controls);
    box.append(card);
  }
}
action(async () => {
  if (await profile()) await load();
})();
