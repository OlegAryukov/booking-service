import { el, node, option, button, money, today, api, action } from './common.js';

export function planner(business, afterLoad, quoteMove) {
  let calendar,
    quoted = null;
  const date = el('date'),
    room = el('room'),
    start = el('start'),
    end = el('end');
  date.value = today();
  date.min = today();
  const url = '/api/public/calendars/' + business;
  const interval = () => ({
    roomId: room.value,
    starts: date.value + 'T' + start.value,
    ends: date.value + 'T' + end.value,
  });
  function resetQuote() {
    quoted = null;
    el('amount').textContent = '';
  }
  for (const field of [date, room, start, end]) field.addEventListener('input', resetQuote);

  function choose(id, a, b) {
    room.value = id;
    start.value = a;
    end.value = b;
    resetQuote();
    el('reserve').scrollIntoView({ block: 'center' });
  }
  function free(card, id, a, b) {
    if (a >= b) return;
    card.append(button(a + '–' + b + ' · свободно', () => choose(id, a, b)));
  }
  let loadId = 0;
  async function load() {
    const seq = ++loadId,
      day = date.value;
    const result = await api(url + '?date=' + day);
    if (seq !== loadId) return;
    calendar = result;
    const chosen = room.value;
    room.replaceChildren(...calendar.rooms.map((r) => option(r.id, r.name)));
    if (calendar.rooms.some((r) => r.id === chosen)) room.value = chosen;
    const weekDay = new Date(day + 'T12:00:00Z').getUTCDay() || 7;
    const box = el('calendar');
    box.replaceChildren(
      node('h2', calendar.business.name),
      node('p', 'Часовой пояс студии · ' + calendar.timezone),
    );
    if (!calendar.rooms.length) box.append(node('p', 'Залы пока не добавлены.'));
    for (const r of calendar.rooms) {
      const card = node('article');
      card.className = 'card';
      card.append(node('h3', r.name), node('p', 'Основной тариф · ' + money(r.hourlyRate) + '/ч'));
      const open = r.weekdays.includes(weekDay);
      let cursor = r.opens.slice(0, 5);
      const closing = r.closes.slice(0, 5);
      if (day === today()) {
        const earliest = new Intl.DateTimeFormat('sv-SE', {
          timeZone: calendar.timezone,
          hour: '2-digit',
          minute: '2-digit',
        }).format(new Date(Date.now() + 60000));
        if (earliest > cursor) cursor = earliest;
        if (earliest === '00:00') cursor = closing;
      }
      if (!open) card.append(node('p', 'Выходной'));
      for (const busy of calendar.busy.filter((x) => x.roomId === r.id)) {
        const a = busy.starts.slice(11, 16),
          b = busy.ends.slice(11, 16);
        if (open) free(card, r.id, cursor, a < closing ? a : closing);
        card.append(node('p', a + '–' + b + ' · занято'));
        if (b > cursor) cursor = b;
      }
      if (open) free(card, r.id, cursor, closing);
      box.append(card);
    }
    await afterLoad?.(calendar, day);
  }
  async function quote() {
    resetQuote();
    if (!room.value || !start.value || !end.value) throw Error('Выберите зал и время');
    const i = interval(),
      amount = await (quoteMove?.(i) ?? api(url + '/quote', 'POST', i));
    if (JSON.stringify(i) !== JSON.stringify(interval())) return;
    quoted = amount;
    el('amount').textContent = 'Стоимость аренды · ' + money(amount);
  }
  el('quote').onclick = action(quote);
  date.onchange = action(load);
  return {
    load,
    interval,
    choose,
    resetQuote,
    get calendar() {
      return calendar;
    },
    get amount() {
      return quoted;
    },
    url,
  };
}
