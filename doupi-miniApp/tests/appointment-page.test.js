const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const path = require('node:path');
test('pending original request can retry when rules are unavailable and campus is unpublished', async () => {
  let page, submitted, redirected;
  const original = { body: { parentName: '原联系人', campusId: 'closed', timeSlot: '原时段', visitDate: '2026-11-15', querySecret: 'a'.repeat(43) } };
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../pages/appointment/appointment.js'), 'utf8'), {
    Page: definition => { page = definition; },
    require: name => name.endsWith('/http') ? { getToken: () => 'a.b.c', request: async () => { throw new Error('规则503'); } } : {
      pending: () => original, shanghaiDate: () => '2026-11-12',
      create: async body => { submitted = body; return { appointmentId: '9' }; }
    },
    wx: { redirectTo: value => { redirected = value.url; } }
  });
  page.setData = patch => Object.assign(page.data, patch);
  await page.load();
  assert.equal(page.data.pending, true);
  await page.submit();
  assert.equal(submitted.campusId, 'closed');
  assert.equal(redirected, '/pages/appointment-detail/appointment-detail?id=9');
});

test('fresh appointment cannot submit without a scanned invitation', async () => {
  let page, created = false;
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../pages/appointment/appointment.js'), 'utf8'), {
    Page: value => { page = value; },
    require: name => name.endsWith('/http') ? { getToken: () => 'token' } : { create: async () => { created = true; } }, wx: {}
  });
  page.setData = patch => Object.assign(page.data, patch);
  page.data.rules = {}; page.data.campuses = [{}]; page.data.agreed = true; page.data.privacy = 'Policy';
  await page.submit(); assert.equal(created, false); assert.match(page.data.error, /扫描/);
});

test('invitation parser rejects arbitrary URL, legacy short keys and malformed keys', () => {
  const invitation = require('../utils/invitation');
  assert.equal(invitation.parse('a'.repeat(32)), 'a'.repeat(32));
  for (const value of ['', 'abcd1234', 'https://other.invalid/?inviteKey=' + 'a'.repeat(32), 'A'.repeat(32)]) assert.equal(invitation.parse(value), '');
});
