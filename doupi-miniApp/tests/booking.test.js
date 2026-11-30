const test = require('node:test');
const assert = require('node:assert/strict');
const store = new Map();
global.wx = {
  getStorageSync: key => store.get(key), setStorageSync: (key, value) => store.set(key, value),
  removeStorageSync: key => store.delete(key), arrayBufferToBase64: b => Buffer.from(b).toString('base64'),
  getRandomValues: ({ length, success }) => success({ randomValues: require('node:crypto').randomBytes(length) })
};
const booking = require('../utils/booking');
test('timeout retry preserves key, body and proof; receipt is stored before clearing command', async () => {
  store.clear(); store.set('token', 'a.b.c'); store.set('userInfo', { identityId: '7' });
  const requests = [];
  wx.request = options => {
    requests.push(options);
    if (requests.length === 1) options.fail({ errMsg: 'timeout' });
    else options.success({ statusCode: 201, data: { code: 0, data: { appointmentId: '9', appointmentNo: 'A9' } } });
  };
  await assert.rejects(booking.create({ parentName: '原姓名' }));
  assert.ok(booking.pending());
  await booking.create({ parentName: '不能替换原正文' });
  assert.deepEqual(requests[0].data, requests[1].data);
  assert.equal(requests[0].header['Idempotency-Key'], requests[1].header['Idempotency-Key']);
  assert.equal(booking.proof('9').querySecret, requests[0].data.querySecret);
  assert.equal(booking.pending(), undefined);
});
test('another identity cannot read stored proof or resume the previous identity command', () => {
  store.set('userInfo', { identityId: '8' });
  assert.equal(booking.proof('9'), undefined);
  assert.equal(booking.pending(), undefined);
});
test('Shanghai calendar day is independent of device time zone', () => {
  assert.equal(booking.shanghaiDate(new Date('2026-11-12T20:00:00Z')), '2026-11-13');
});
test('double submit shares one in-flight create and durable receipt', async () => {
  store.clear(); store.set('token', 'a.b.c'); store.set('userInfo', { identityId: '7' });
  let count = 0;
  wx.request = options => { count++; setTimeout(() => options.success({ statusCode: 201, data: { code: 0, data: { appointmentId: '10', appointmentNo: 'A10' } } }), 5); };
  const result = await Promise.all([booking.create({ parentName: '原姓名' }), booking.create({ parentName: '原姓名' })]);
  assert.equal(count, 1); assert.deepEqual(result[0], result[1]); assert.ok(booking.proof('10'));
});
test('local receipt write failure keeps original command available for safe retry', async () => {
  store.clear(); store.set('token', 'a.b.c'); store.set('userInfo', { identityId: '7' });
  const keys = []; let failReceipt = true;
  wx.setStorageSync = (key, value) => { if (key.includes(':proof:') && failReceipt) throw new Error('storage full'); store.set(key, value); };
  wx.request = options => { keys.push(options.header['Idempotency-Key']); options.success({ statusCode: 201, data: { code: 0, data: { appointmentId: '11', appointmentNo: 'A11' } } }); };
  await assert.rejects(booking.create({ parentName: '原姓名' }), /storage full/);
  assert.ok(booking.pending()); failReceipt = false;
  await booking.create({ parentName: '原姓名' });
  assert.equal(keys[0], keys[1]); assert.ok(booking.proof('11')); assert.equal(booking.pending(), undefined);
});
