const http = require('../../../utils/http');
Page({
  data: { loading: true, busy: false, error: '', campuses: [], index: 0, invitation: null },
  onShow() { this.load(); },
  async load() {
    this.setData({ loading: true, error: '', invitation: null });
    try {
      const [result, invitation] = await Promise.all([http.request('/public/campuses', { auth: false }), http.request('/staff/appointment-invitation')]);
      this.setData({ campuses: result.items, invitation: invitation.inviteKey ? invitation : null });
    } catch (e) { this.setData({ error: e.message || '请使用学校核实并授权的员工账号' }); }
    finally { this.setData({ loading: false }); }
  },
  campus(e) { this.setData({ index: Number(e.detail.value) }); },
  async generate() {
    if (this.data.busy || !this.data.campuses.length) return;
    this.setData({ busy: true, error: '' });
    try {
      const user = wx.getStorageSync('userInfo') || {};
      const owner = user.identityId && String(user.identityId) !== '0' ? 'identity:' + user.identityId : user.userId ? 'staff:' + user.userId : '';
      if (!owner) throw new Error('请先使用学校核实的员工账号登录');
      const invitation = await http.command('/staff/appointment-invitation', { campusId: this.data.campuses[this.data.index].campus_id }, 'invitation:' + owner);
      this.setData({ invitation });
    } catch (e) { this.setData({ error: e.message || '生成失败，请使用原请求重试' }); }
    finally { this.setData({ busy: false }); }
  },
  regenerate() {
    wx.showModal({ title: '更新预约二维码', content: '更新后旧码立即失效，已成功提交的预约不受影响。', success: r => { if (r.confirm) this.generate(); } });
  },
  save() { const qr = this.selectComponent('#invitationQr'); if (qr) qr.handleDownload(); }
});
