const http = require('./http');
const creating = new Map();
function identity() {
  const user = wx.getStorageSync('userInfo') || {};
  if (!http.getToken() || !user.identityId || String(user.identityId) === '0') throw new Error('请先使用本人微信登录');
  return String(user.identityId);
}
function key(action) { return 'booking:' + identity() + ':' + action; }
function pending() { return wx.getStorageSync(key('create')); }
function proof(id) { return wx.getStorageSync(key('proof:' + id)); }
function randomSecret() {
  return new Promise((resolve, reject) => {
    if (typeof wx.getRandomValues !== 'function') return reject(new Error('请升级微信后重试'));
    wx.getRandomValues({ length: 32, success: r => resolve(wx.arrayBufferToBase64(r.randomValues).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')), fail: reject });
  });
}
function create(form) {
  const owner = identity();
  if (creating.has(owner)) return creating.get(owner);
  const promise = createOnce(form).finally(() => creating.delete(owner));
  creating.set(owner, promise);
  return promise;
}
async function createOnce(form) {
  const owner = identity(), storageKey = key('create');
  const original = wx.getStorageSync(storageKey);
  const body = original ? original.body : { ...form, querySecret: await randomSecret() };
  if (identity() !== owner) throw new Error('登录身份已变更，请重新打开预约页');
  const result = await http.command('/public/appointments', body, storageKey, { retainOnSuccess: true });
  if (identity() !== owner) throw new Error('登录身份已变更');
  // Receipt must be durable before the original command can be discarded.
  const saved = wx.getStorageSync(storageKey);
  wx.setStorageSync(key('proof:' + result.appointmentId), { appointmentNo: result.appointmentNo, querySecret: saved.body.querySecret });
  wx.removeStorageSync(storageKey);
  return result;
}
function cancel(detail, reason) {
  const saved = proof(detail.appointmentId);
  if (!saved) return Promise.reject(new Error('本机没有取消凭证，请联系学校核实；请勿用手机号查找他人预约'));
  return http.command('/public/appointments/' + detail.appointmentId + '/cancel',
    { ...saved, expectedVersion: detail.version, reason }, key('cancel:' + detail.appointmentId));
}
function shanghaiDate(date = new Date()) { return new Date(date.getTime() + 8 * 3600000).toISOString().slice(0, 10); }
function statusText(status) { return ({ PENDING: '待学校确认', APPROVED: '已确认', CANCELLED: '已取消', VERIFIED: '已到校' })[status] || '状态待核实'; }
module.exports = { create, cancel, pending, proof, shanghaiDate, statusText, identity };
