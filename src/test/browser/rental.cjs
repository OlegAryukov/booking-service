const { chromium } = require('playwright');
const assert = require('node:assert/strict');
(async () => {
  const browser = await chromium.launch({ args: ['--no-sandbox'] });
  let admin;
  try {
    admin = await browser.newPage({ viewport: { width: 375, height: 812 } });
    const client = await browser.newPage({ viewport: { width: 375, height: 812 } });
    const errors = [];
    const prefix = '79' + require('node:crypto').randomInt(10000000, 100000000);

    for (const p of [client, admin]) {
      p.on('pageerror', (e) => errors.push(String(e)));
      p.setDefaultTimeout(7500);
    }
    const url = process.env.RENTAL_TEST_URL || 'http://127.0.0.1:8080';
    async function login(p, phone) {
      await p.getByLabel('Телефон', { exact: true }).fill(phone);
      await p.getByRole('button', { name: 'Получить код' }).click();
      await p.getByText('Код для демо — 0000', { exact: true }).waitFor();
      await p.getByLabel('Код подтверждения').fill('0000');
      await p.getByRole('button', { name: 'Войти', exact: true }).click();
    }
    await admin.goto(url + '/admin');
    await login(admin, prefix + '1');
    await admin.getByLabel('Название студии').fill('Студия на Тверской');
    await admin.getByRole('button', { name: 'Создать бизнес' }).click();
    await admin.locator('#roomForm input[name=name]').fill('Большой зал');
    await admin.getByRole('button', { name: 'Добавить тариф' }).click();
    const day = new Date(Date.now() + 2 * 86400000).toISOString().slice(0, 10);
    const weekday = new Date(day + 'T12:00Z').getUTCDay() || 7;
    await admin.locator('#rates select').selectOption(String(weekday));
    await admin.getByRole('button', { name: 'Сохранить зал' }).click();
    await admin.getByText('Настройки зала сохранены').waitFor();
    const link = await admin.locator('#publicLink').getAttribute('href');
    await client.goto(url + link);
    await client.locator('#room option').first().waitFor({ state: 'attached' });
    await client.locator('#date').fill(day);
    await client.locator('#start').fill('17:30');
    await client.locator('#end').fill('19:00');
    await client.getByRole('button', { name: 'Рассчитать стоимость' }).click();
    await client.locator('#amount').filter({ hasText: 'Стоимость' }).waitFor();
    assert.match((await client.locator('#amount').innerText()).replace(/\s/g, ''), /2000/);
    await login(client, prefix + '2');
    await client.getByRole('button', { name: 'Подтвердить бронь' }).click();
    await client.getByRole('heading', { name: 'Студия на Тверской · Большой зал' }).waitFor();
    assert.equal(await client.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    await admin.locator('#date').fill(day);
    await admin.getByRole('button', { name: 'Перенести', exact: true }).click();
    await admin.locator('#start').fill('19:00');
    await admin.locator('#end').fill('20:00');
    await admin.getByRole('button', { name: 'Сохранить перенос' }).click();
    await admin.getByText('Бронь сохранена').waitFor();
    await client.reload();
    client.on('dialog', (d) => d.accept());
    await client.getByRole('button', { name: 'Отменить бронь' }).click();
    await client.getByText('Бронь отменена', { exact: true }).waitFor();
    await client.goto(url + link);
    await client.locator('#date').fill(day);
    await client.getByRole('button', { name: '09:00–22:00 · свободно' }).waitFor();
    await admin.goto(url + '/mock');
    for (let i = 0; i < 10; i++) {
      await admin.getByRole('button', { name: 'Обновить журнал' }).click();
      if ((await admin.locator('#receipts').innerText()).endsWith('3')) break;
      await new Promise((resolve) => setTimeout(resolve, 500));
    }
    assert.match(await admin.locator('#receipts').innerText(), /3$/);
    assert.deepEqual(errors, []);
    console.log(
      'Chromium 375px: registration, tariff editor, quote 2000, client reservation, admin move, client cancellation, free interval, 3 delivered events OK',
    );
  } catch (e) {
    if (admin)
      console.log(
        (await admin.locator('body').innerText()).slice(0, 2000),
        await admin
          .locator('input:invalid')
          .evaluateAll((nodes) => nodes.map((n) => [n.name, n.value, n.validationMessage])),
      );
    throw e;
  } finally {
    await browser.close();
  }
})().catch((err) => {
  console.error(err);
  process.exit(1);
});
