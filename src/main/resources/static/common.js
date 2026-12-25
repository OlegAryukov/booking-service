export const el = (id) => document.getElementById(id);
export function node(tag, text) {
  const item = document.createElement(tag);
  if (text !== undefined) item.textContent = text;
  return item;
}
export function message(text) {
  el('message').textContent = text;
}
export function action(fn) {
  return async (event) => {
    event?.preventDefault();
    const button = event?.submitter ?? event?.currentTarget;
    if (button && 'disabled' in button) button.disabled = true;
    try {
      message('');
      await fn(event);
    } catch (error) {
      message(error.message);
    } finally {
      if (button && 'disabled' in button) button.disabled = false;
    }
  };
}
export async function api(url, method = 'GET', body, key) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (key) headers['Idempotency-Key'] = key;
  const response = await fetch(url, { method, headers, body: JSON.stringify(body) });
  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw Object.assign(new Error(data.detail || data.message || 'Ошибка запроса ' + response.status), {
      status: response.status,
    });
  }
  return response.status === 204 ? null : response.json();
}
let actor = '';
export async function profile(required = true) {
  try {
    const me = await api('/api/me');
    actor = me.phone;
    el('logout').hidden = false;
    return me;
  } catch (error) {
    if (error.status !== 401) throw error;
    if (required) location.replace('/?next=' + encodeURIComponent(location.pathname));
    return null;
  }
}
el('logout').onclick = action(async () => {
  await api('/api/auth/logout', 'POST', {});
  location.href = '/';
});

// Запрос с потерянным ответом получает тот же ключ даже после перезагрузки вкладки.
export async function command(url, method, body) {
  const slot = JSON.stringify([actor, url, method, body]);
  const key = sessionStorage.getItem(slot) || crypto.randomUUID();
  sessionStorage.setItem(slot, key);
  const result = await api(url, method, body, key);
  sessionStorage.removeItem(slot);
  return result;
}
export function login(box, done) {
  const form = node('form'),
    phone = node('input'),
    code = node('input'),
    request = node('button', 'Получить код');
  form.className = 'stack';
  request.className = 'secondary';
  phone.type = 'tel';
  phone.required = true;
  phone.autocomplete = 'tel';
  code.inputMode = 'numeric';
  code.required = true;
  code.autocomplete = 'one-time-code';
  request.type = 'button';
  for (const [title, input] of [
    ['Телефон', phone],
    ['Код подтверждения (для демо 0000)', code],
  ]) {
    const label = node('label', title);
    label.append(input);
    form.append(label);
  }
  request.onclick = action(async () => {
    await api('/api/auth/request-code', 'POST', { phone: phone.value });
    message('Код для демо — 0000');
    code.focus();
  });
  form.append(request, node('button', 'Войти'));
  form.onsubmit = action(async () => {
    await api('/api/auth/verify', 'POST', { phone: phone.value, code: code.value });
    await done(await profile());
  });
  box.replaceChildren(form);
}
export const days = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс'];
export const money = (n) => new Intl.NumberFormat('ru-RU', { style: 'currency', currency: 'RUB' }).format(n);
export const statuses = { BOOKED: 'Забронировано', CONFIRMED: 'Подтверждено', CANCELLED: 'Отменено' };
export function today() {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Moscow' }).format(new Date());
}
export function option(value, text) {
  const opt = node('option', text);
  opt.value = value;
  return opt;
}
export function button(text, fn) {
  const b = node('button', text);
  b.type = 'button';
  b.onclick = action(fn);
  return b;
}
