import { el, node, button, action, api, profile, command, money, statuses, message } from './common.js';
async function load() {
  const history = await api('/api/me/bookings'),
    box = el('history');
  box.replaceChildren();
  if (!history.length) box.append(node('p', 'Бронирований пока нет. Для аренды откройте ссылку студии.'));
  for (const item of history) {
    const b = item.booking,
      card = node('article');
    card.className = 'card';
    card.append(
      node('h2', item.businessName + ' · ' + item.roomName),
      node('p', b.starts.slice(0, 16).replace('T', ' ') + '–' + b.ends.slice(11, 16) + ' · Москва'),
      node('p', statuses[b.status] + ' · ' + money(b.amount)),
    );
    if (b.status !== 'CANCELLED' && new Date(b.starts + '+03:00') > new Date())
      card.append(
        button('Отменить бронь', async () => {
          if (!confirm('Отменить бронь и освободить время?')) return;
          await command('/api/bookings/' + b.id + '/cancel', 'POST', { revision: b.revision });
          await load();
          message('Бронь отменена');
        }),
      );
    box.append(card);
  }
}
action(async () => {
  if (await profile()) await load();
})();
