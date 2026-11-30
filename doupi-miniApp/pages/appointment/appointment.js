const http = require('../../utils/http');
const booking = require('../../utils/booking');
const invitation = require('../../utils/invitation');
Page({
  data: { loading: true, busy: false, pending: false, error: '', campuses: [], slots: [], campusIndex: 0, slotIndex: 0,
    form: { parentName: '', parentPhone: '', studentName: '', studentGrade: '', visitDate: '', remark: '' }, agreed: false, privacy: '' },
  onLoad(options = {}) { this.setData({ inviteKey: invitation.parse(options.inviteKey || options.scene) }); this.load(); },
  scan() { invitation.scan(); },
  async load() {
    this.setData({ loading: true, error: '' });
    let pending; try { pending = booking.pending(); } catch (_) {}
    this.setData({ pending: !!pending });
    if (pending) this.setData({ form: pending.body });
    try {
      const [campuses, rules, site] = await Promise.all([http.request('/public/campuses', { auth: false }),
        http.request('/public/appointment-rules', { auth: false }), http.request('/public/site', { auth: false })]);
      const start = booking.shanghaiDate(), end = booking.shanghaiDate(new Date(Date.now() + rules.openDaysAhead * 86400000));
      const slots = rules.timeSlots.map(slot => slot.name);
      this.setData({ campuses: campuses.items, slots, start, end, rules,
        privacy: (site.config || {}).privacy_policy || '', pending: !!pending,
        form: pending ? pending.body : { ...this.data.form, visitDate: this.data.form.visitDate || start },
        campusIndex: pending ? Math.max(0, campuses.items.findIndex(c => c.campus_id === pending.body.campusId)) : 0,
        slotIndex: pending ? Math.max(0, slots.indexOf(pending.body.timeSlot)) : 0 });
    } catch (e) { this.setData({ error: e.message || '预约规则暂不可用' }); }
    finally { this.setData({ loading: false }); }
  },
  input(e) { this.setData({ ['form.' + e.currentTarget.dataset.field]: e.detail.value }); },
  campus(e) { this.setData({ campusIndex: Number(e.detail.value) }); },
  slot(e) { this.setData({ slotIndex: Number(e.detail.value) }); },
  date(e) { this.setData({ 'form.visitDate': e.detail.value }); },
  agree(e) { this.setData({ agreed: e.detail.value.includes('agree') }); },
  login() { wx.navigateTo({ url: '/pages/login/login?redirect=' + encodeURIComponent('/pages/appointment/appointment?inviteKey=' + (this.data.inviteKey || '')) }); },
  async submit() {
    if (this.data.busy) return;
    if (!http.getToken()) { this.login(); return; }
    if (!this.data.pending && !this.data.inviteKey) { this.setData({ error: '请先扫描招生老师的预约二维码' }); return; }
    if (!this.data.pending && (!this.data.rules || !this.data.campuses.length)) { this.setData({ error: '学校尚未开放预约' }); return; }
    if (!this.data.pending && (!this.data.agreed || !this.data.privacy)) { this.setData({ error: '请先阅读并同意学校隐私说明' }); return; }
    this.setData({ busy: true, error: '' });
    try {
      const body = this.data.pending ? this.data.form : { ...this.data.form, inviteKey: this.data.inviteKey, campusId: this.data.campuses[this.data.campusIndex].campus_id, timeSlot: this.data.slots[this.data.slotIndex] };
      const result = await booking.create(body);
      this.setData({ pending: false });
      wx.redirectTo({ url: '/pages/appointment-detail/appointment-detail?id=' + result.appointmentId });
    } catch (e) {
      let pending = false; try { pending = !!booking.pending(); } catch (_) {}
      this.setData({ error: e.message || '提交失败，请稍后重试', pending });
    } finally { this.setData({ busy: false }); }
  }
});
