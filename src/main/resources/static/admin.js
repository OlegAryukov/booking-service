import {
  el,
  node,
  button,
  option,
  days,
  money,
  statuses,
  command,
  api,
  profile,
  action,
  message,
} from './common.js';
import { planner } from './planner.js';

let plan,
  moving = null;
const roomForm = el('roomForm'),
  edit = el('editRoom'),
  week = el('week');
for (const [index, name] of days.entries()) {
  const label = node('label', name),
    input = node('input');
  input.type = 'checkbox';
  input.value = index + 1;
  label.prepend(input);
  week.append(label);
}
function rateRow(rate = { weekday: 1, starts: '18:00', ends: '22:00', minMinutes: 1, hourlyRate: 1500 }) {
  const row = node('fieldset');
  row.append(node('legend', 'Тариф'));
  for (const [field, title, type] of [
    ['weekday', 'День недели', 'select'],
    ['starts', 'Начало', 'time'],
    ['ends', 'Окончание', 'time'],
    ['minMinutes', 'При аренде от, минут', 'number'],
    ['hourlyRate', 'Цена, ₽/час', 'number'],
  ]) {
    const label = node('label', title),
      input = node(type === 'select' ? 'select' : 'input');
    input.name = field;
    input.required = true;
    if (type === 'select') input.append(...days.map((day, i) => option(i + 1, day)));
    else {
      input.type = type;
      if (type === 'number') {
        input.min = field === 'hourlyRate' ? '.01' : '1';
        input.step = field === 'hourlyRate' ? '.01' : '1';
      }
    }
    input.value = type === 'time' ? rate[field].slice(0, 5) : rate[field];
    label.append(input);
    row.append(label);
  }
  const remove = button('Убрать тариф', () => row.remove());
  remove.className = 'quiet';
  row.append(remove);
  el('rates').append(row);
}
el('addRate').onclick = () => rateRow();
function fillRoom() {
  const r = plan.calendar.rooms.find((r) => r.id === edit.value);
  el('rates').replaceChildren();
  for (const [field, val] of Object.entries({
    name: r?.name || '',
    opens: r?.opens.slice(0, 5) || '09:00',
    closes: r?.closes.slice(0, 5) || '22:00',
    hourlyRate: r?.hourlyRate || 1000,
  }))
    roomForm.elements[field].value = val;
  week
    .querySelectorAll('input')
    .forEach((input) => (input.checked = (r?.weekdays || [1, 2, 3, 4, 5, 6, 7]).includes(+input.value)));
  r?.tariffs.forEach(rateRow);
}
edit.onchange = fillRoom;
roomForm.onsubmit = action(async () => {
  const data = new FormData(roomForm);
  const tariffs = [...el('rates').children].map((row) => {
    const v = (name) => row.querySelector('[name="' + name + '"]').value;
    return {
      weekday: +v('weekday'),
      starts: v('starts'),
      ends: v('ends'),
      minMinutes: +v('minMinutes'),
      hourlyRate: +v('hourlyRate'),
    };
  });
  const result = await command(
    '/api/admin/rooms' + (edit.value ? '/' + edit.value : ''),
    edit.value ? 'PUT' : 'POST',
    {
      name: data.get('name'),
      opens: data.get('opens'),
      closes: data.get('closes'),
      hourlyRate: +data.get('hourlyRate'),
      weekdays: [...week.querySelectorAll(':checked')].map((i) => +i.value),
      tariffs,
    },
  );
  await plan.load();
  edit.value = result.id;
  fillRoom();
  message('Настройки зала сохранены');
});
el('businessForm').onsubmit = action(async (e) => {
  await command('/api/admin/business', 'POST', { name: new FormData(e.target).get('name') });
  location.reload();
});
function resetMove() {
  moving = null;
  el('editorTitle').textContent = 'Новая бронь';
  el('submitBooking').textContent = 'Создать бронь';
  el('resetMove').hidden = true;
  el('client').disabled = false;
  el('client').value = '';
  plan.resetQuote();
}
el('resetMove').onclick = resetMove;
el('newBooking').onclick = () => {
  resetMove();
  el('editorTitle').scrollIntoView({ block: 'center' });
  el('room').focus({ preventScroll: true });
};
el('openSettings').onclick = () => {
  el('settings').open = true;
  el('settings').scrollIntoView({ block: 'start' });
  edit.focus({ preventScroll: true });
};
async function draw(calendar, day) {
  const prev = edit.value;
  edit.replaceChildren(option('', 'Новый зал'), ...calendar.rooms.map((r) => option(r.id, r.name)));
  if (calendar.rooms.some((r) => r.id === prev)) edit.value = prev;
  if (!calendar.rooms.length) el('settings').open = true;
  const list = await api('/api/admin/bookings?date=' + day);
  if (day !== el('date').value) return;
  const box = el('bookings');
  box.replaceChildren();
  if (!list.length) {
    const empty = node('p', 'За выбранный день броней нет.');
    empty.className = 'empty';
    box.append(empty);
  }
  for (const b of list) {
    const card = node('article');
    card.className = 'record';
    const heading = node('div');
    heading.append(
      node('strong', calendar.rooms.find((r) => r.id === b.roomId)?.name),
      node('p', b.starts.slice(11, 16) + '–' + b.ends.slice(11, 16)),
    );
    const client = node('div');
    client.append(node('p', '+' + b.clientPhone), node('strong', money(b.amount)));
    const status = node('span', statuses[b.status]);
    status.className = 'badge ' + b.status.toLowerCase();
    card.append(heading, client, status);
    if (b.status !== 'CANCELLED' && new Date(b.starts + '+03:00') > new Date()) {
      const controls = node('div');
      controls.className = 'record-actions';
      const move = button('Перенести', () => {
        moving = b;
        el('client').value = b.clientPhone;
        el('client').disabled = true;
        el('editorTitle').textContent = 'Перенос брони';
        el('submitBooking').textContent = 'Сохранить перенос';
        el('resetMove').hidden = false;
        plan.choose(b.roomId, b.starts.slice(11, 16), b.ends.slice(11, 16));
      });
      move.className = 'secondary';
      const cancel = button('Отменить', async () => {
        if (!confirm('Отменить эту бронь?')) return;
        await command('/api/admin/bookings/' + b.id + '/cancel', 'POST', { revision: b.revision });
        resetMove();
        await plan.load();
        message('Бронь отменена');
      });
      cancel.className = 'danger';
      controls.append(move, cancel);
      card.append(controls);
    }
    box.append(card);
  }
}
el('reserve').onsubmit = action(async () => {
  const interval = plan.interval();
  if (moving)
    await command('/api/admin/bookings/' + moving.id, 'PUT', {
      interval,
      revision: moving.revision,
      expectedAmount: plan.amount,
    });
  else
    await command('/api/admin/bookings', 'POST', {
      interval,
      clientPhone: el('client').value,
      expectedAmount: plan.amount,
    });
  resetMove();
  await plan.load();
  message('Бронь сохранена');
});
action(async () => {
  const me = await profile();
  if (!me) return;
  if (!me.business) {
    el('onboard').hidden = false;
    return;
  }
  const link = el('publicLink');
  link.href = '/c/' + me.business.id;
  link.title = location.origin + link.pathname;
  plan = planner(me.business.id, draw, (i) =>
    moving
      ? api('/api/admin/bookings/' + moving.id + '/quote', 'POST', { interval: i, revision: moving.revision })
      : null,
  );
  await plan.load();
  fillRoom();
  el('workspace').hidden = false;
  el('adminActions').hidden = false;
})();
