const http = require('../../utils/http');
const booking = require('../../utils/booking');
Page({
  data: { loading: true, busy: false, detail: null, error: '', canCancel: false },
  onLoad(options) { this.id = String(options.id || options.appointmentId || ''); },
  onShow() { this.load(); },
  async load() {
    this.setData({ loading: true, detail: null, canCancel: false, error: '' });
    try {
      if (!/^[1-9][0-9]*$/.test(this.id)) throw new Error('预约编号无效');
      const detail = await http.request('/visitor/appointments/' + this.id);
      this.setData({ detail, statusText: booking.statusText(detail.status), canCancel: ['PENDING', 'APPROVED'].includes(detail.status) });
    } catch (e) { this.setData({ error: e.message || '暂时无法读取预约' }); }
    finally { this.setData({ loading: false }); }
  },
  cancel() {
    if (this.data.busy || !this.data.detail) return;
    const detail = this.data.detail;
    wx.showModal({ title: '确认取消预约', content: detail.campusName + '，' + detail.visitDate + ' ' + detail.timeSlot + '。取消后到校凭证将失效。',
      success: async result => {
        if (!result.confirm) return;
        this.setData({ busy: true, error: '' });
        try { await booking.cancel(detail, '家长主动取消'); await this.load(); }
        catch (e) { this.setData({ error: e.message || '取消结果尚未确认，请使用原请求重试' }); }
        finally { this.setData({ busy: false }); }
      } });
  },
  copy() { if (this.data.detail) wx.setClipboardData({ data: this.data.detail.appointmentNo }); }
});
