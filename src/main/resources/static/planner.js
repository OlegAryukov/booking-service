import { el, node, option, button, money, today, api, action } from './common.js';

const minutes = (time) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
const clock = (minute) => [Math.floor(minute / 60), minute % 60].map((n) => String(n).padStart(2, '0')).join(':');
const range = (block) => clock(block.start) + '–' + clock(block.end);
const weekday = (day) => new Date(day + 'T12:00:00Z').getUTCDay() || 7;

function segments(room, reservations, day, earliest) {
  const opening = minutes(room.opens);
  const closing = minutes(room.closes);
  const isOpen = room.weekdays.includes(weekday(day));
  let cursor = Math.max(opening, earliest);
  const blocks = [];
  for (const b of reservations) {
    const start = minutes(b.starts.slice(11, 16));
    const end = minutes(b.ends.slice(11, 16));
    if (isOpen && cursor < Math.min(start, closing)) blocks.push({ start: cursor, end: Math.min(start, closing), free: true });
    blocks.push({ start, end, free: false });
    cursor = Math.max(cursor, end);
  }
  if (isOpen && cursor < closing) blocks.push({ start: cursor, end: closing, free: true });
  return { room, opening, closing, isOpen, blocks };
}

function publicCards(box, schedules, choose) {
  for (const { room, blocks, isOpen } of schedules) {
    const article = node('article');
    article.className = 'room-card';
    const header = node('header');
    header.append(node('h3', room.name), node('p', money(room.hourlyRate) + ' / ч · базовый тариф'));
    const intervals = node('div');
    intervals.className = 'intervals';
    for (const b of blocks) {
      intervals.append(b.free ? button(range(b) + ' · свободно', () => choose(room.id, b)) : node('span', range(b) + ' · занято'));
    }
    if (!blocks.length) intervals.append(node('p', isOpen ? 'Свободного времени нет' : 'Выходной'));
    article.append(header, intervals);
    box.append(article);
  }
}

function timeGrid(box, schedules, choose) {
  const edges = schedules.flatMap(({ opening, closing, blocks }) => [opening, closing, ...blocks.flatMap((b) => [b.start, b.end])]);
  const first = Math.floor(Math.min(...edges) / 60) * 60;
  const last = Math.ceil(Math.max(...edges) / 60) * 60;
  const percent = (n) => ((n - first) / (last - first)) * 100 + '%';

  const scroll = node('div');
  scroll.className = 'timeline-scroll';
  scroll.tabIndex = 0;
  scroll.setAttribute('role', 'region');
  scroll.setAttribute('aria-label', 'Шкала времени по залам');
  const grid = node('div');
  grid.className = 'timeline';
  grid.style.setProperty('--hour', 6000 / (last - first) + '%');

  const heading = node('div');
  heading.className = 'timeline-row timeline-header';
  const headingName = node('div', 'Зал');
  headingName.className = 'timeline-name';
  const scale = node('div');
  scale.className = 'timeline-track';
  for (let hour = first; hour < last; hour += 60) {
    const label = node('span', clock(hour));
    label.className = 'axis-label';
    label.style.left = percent(hour);
    scale.append(label);
  }
  heading.append(headingName, scale);
  grid.append(heading);

  for (const { room, blocks, isOpen } of schedules) {
    const row = node('div');
    row.className = 'timeline-row';
    const name = node('div');
    name.className = 'timeline-name';
    name.append(node('strong', room.name), node('small', money(room.hourlyRate) + ' / ч'));
    const track = node('div');
    track.className = 'timeline-track';
    if (!blocks.length) {
      const note = node('span', isOpen ? 'Нет свободного времени' : 'Выходной');
      note.className = 'timeline-closed muted';
      track.append(note);
    }
    for (const b of blocks) {
      const label = range(b) + (b.free ? ' · свободно' : ' · занято');
      const item = b.free ? button(range(b), () => choose(room.id, b)) : node('span', range(b));
      item.className = 'timeline-block ' + (b.free ? 'free' : 'busy');
      item.setAttribute('aria-label', label + ' · ' + room.name);
      item.title = label;
      item.style.left = percent(b.start);
      item.style.right = 100 - parseFloat(percent(b.end)) + '%';
      track.append(item);
    }
    row.append(name, track);
    grid.append(row);
  }
  scroll.append(grid);
  const legend = node('div');
  legend.className = 'legend';
  for (const [label, marker] of [['Свободно', 'free-key'], ['Занято', 'busy-key']]) {
    const key = node('span', label);
    const swatch = node('i');
    swatch.className = marker;
    swatch.setAttribute('aria-hidden', 'true');
    key.prepend(swatch);
    legend.append(key);
  }
  box.append(legend, scroll);
}

export function planner(business, afterLoad, quoteMove) {
  let calendar, loadedDay, quoted = null, loadId = 0, quoteId = 0;
  const date = el('date'), room = el('room'), start = el('start'), end = el('end');
  const filter = el('roomFilter'), available = el('availableOnly');
  const url = '/api/public/calendars/' + business;
  const interval = () => ({
    roomId: room.value,
    starts: date.value + 'T' + start.value,
    ends: date.value + 'T' + end.value,
  });
  date.value = today();
  date.min = today();

  function resetQuote() {
    quoteId++;
    quoted = null;
    el('amount').textContent = '';
  }
  function choose(id, a, b) {
    room.value = id;
    start.value = a;
    end.value = b;
    resetQuote();
    el('editorTitle')?.scrollIntoView({ block: 'nearest' });
    if (!filter) el('reserve').scrollIntoView({ block: 'center' });
    start.focus({ preventScroll: true });
  }
  function selectBlock(id, b) {
    const existingFits = start.value && end.value && start.value < end.value &&
      minutes(start.value) >= b.start && minutes(end.value) <= b.end;
    choose(id, existingFits ? start.value : clock(b.start), existingFits ? end.value : clock(b.end));
  }

  function draw() {
    if (!calendar || loadedDay !== date.value) return;
    const box = el('calendar');
    const previous = box.querySelector('.timeline-scroll');
    const day = loadedDay;
    const now = new Date();
    const localClock = new Intl.DateTimeFormat('sv-SE', {
      timeZone: calendar.timezone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
    }).format(now);
    const earliest = day === today() ? minutes(localClock) + 1 : 0;
    const byRoom = new Map();
    for (const b of calendar.busy) {
      if (!byRoom.has(b.roomId)) byRoom.set(b.roomId, []);
      byRoom.get(b.roomId).push(b);
    }
    const a = start.value, b = end.value;
    const validRange = Boolean(a && b && a < b);
    const schedules = calendar.rooms
      .filter((r) => !filter?.value || r.id === filter.value)
      .map((r) => segments(r, byRoom.get(r.id) ?? [], day, earliest))
      .filter((s) => !available?.checked || !validRange ||
        s.blocks.some((block) => block.free && block.start <= minutes(a) && block.end >= minutes(b)));
    if (filter) {
      const hint = el('filterHint');
      hint.hidden = !available.checked;
      hint.textContent = validRange
        ? 'Свободное время: ' + a + '–' + b
        : 'Укажите начало и окончание в форме брони.';
      el('calendarMeta').textContent = 'Залы: ' + schedules.length + ' из ' + calendar.rooms.length + ' · Москва';
    }
    box.replaceChildren();
    if (!schedules.length) {
      const empty = node('p', calendar.rooms.length ? 'На это время подходящих залов нет.' : 'Залы пока не добавлены.');
      empty.className = 'empty';
      box.append(empty);
    } else if (filter) {
      timeGrid(box, schedules, selectBlock);
      const current = box.querySelector('.timeline-scroll');
      if (previous) {
        current.scrollLeft = previous.scrollLeft;
        current.scrollTop = previous.scrollTop;
      }
    } else {
      publicCards(box, schedules, selectBlock);
    }
  }

  async function load() {
    if (!date.value) return;
    const seq = ++loadId, day = date.value;
    const result = await api(url + '?date=' + day);
    if (seq !== loadId || day !== date.value) return;
    calendar = result;
    loadedDay = day;
    const rooms = calendar.rooms;
    const selected = room.value;
    room.replaceChildren(...rooms.map((r) => option(r.id, r.name)));
    if (rooms.some((r) => r.id === selected)) room.value = selected;
    if (filter) {
      const filtered = filter.value;
      filter.replaceChildren(option('', 'Все залы'), ...rooms.map((r) => option(r.id, r.name)));
      if (rooms.some((r) => r.id === filtered)) filter.value = filtered;
    }
    el('studioName').textContent = calendar.business.name;
    el('studioName').hidden = false;
    draw();
    await afterLoad?.(calendar, day);
  }

  for (const field of [date, room, start, end]) field.addEventListener('input', resetQuote);
  for (const field of [filter, available, start, end]) field?.addEventListener('change', draw);

  async function quote() {
    resetQuote();
    if (!room.value || !start.value || !end.value) throw Error('Выберите зал и время');
    const seq = quoteId;
    const i = interval();
    const amount = await (quoteMove?.(i) ?? api(url + '/quote', 'POST', i));
    if (seq !== quoteId || JSON.stringify(i) !== JSON.stringify(interval())) return;
    quoted = amount;
    el('amount').textContent = 'Стоимость аренды · ' + money(amount);
  }
  el('quote').onclick = action(quote);
  date.onchange = action(load);
  return { load, interval, choose, resetQuote, get calendar() { return calendar; }, get amount() { return quoted; }, url };
}
