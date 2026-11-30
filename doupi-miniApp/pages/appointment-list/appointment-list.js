const http = require('../../utils/http');
const booking = require('../../utils/booking');
Page({
  data: { loading: true, items: [], error: '' },
  onShow() { this.load(); },
  async load() {
    this.setData({ loading: true, items: [], error: '' });
    try {
      const result = await http.request('/visitor/appointments');
      this.setData({ items: result.items.map(item => ({ ...item, statusText: booking.statusText(item.status) })) });
    } catch (e) { this.setData({ error: e.message || '暂时无法读取本人预约' }); }
    finally { this.setData({ loading: false }); }
  },
  detail(e) { wx.navigateTo({ url: '/pages/appointment-detail/appointment-detail?id=' + e.currentTarget.dataset.id }); },
  create() {
    let pending; try { pending = booking.pending(); } catch (_) {}
    if (pending) wx.navigateTo({ url: '/pages/appointment/appointment' });
    else require('../../utils/invitation').scan();
  },
  login() { wx.navigateTo({ url: '/pages/login/login?redirect=' + encodeURIComponent('/pages/appointment-list/appointment-list') }); },
  onPullDownRefresh() { this.load().finally(() => wx.stopPullDownRefresh()); }
});
