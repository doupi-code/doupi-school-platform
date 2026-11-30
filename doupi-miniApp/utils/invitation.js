// An invitation is admission provenance, never a staff session or reception grant.
function parse(value) {
  const raw = String(value || '').trim();
  return /^[a-f0-9]{32}$/.test(raw) ? raw : '';
}
function scan() {
  wx.scanCode({ onlyFromCamera: false, scanType: ['qrCode'], success(result) {
    const key = parse(result.result);
    if (!key) { wx.showToast({ title: '请扫描招生老师的新预约码', icon: 'none' }); return; }
    wx.navigateTo({ url: '/pages/appointment/appointment?inviteKey=' + key });
  }, fail(error) {
    if (!/cancel/.test(error.errMsg || '')) wx.showToast({ title: '扫码失败，请重试', icon: 'none' });
  } });
}
module.exports = { parse, scan };
