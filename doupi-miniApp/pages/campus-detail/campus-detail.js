const http = require('../../utils/http');
Page({
 data: { loading: true, campus: null, error: '' },
 onLoad(options) { this.id = options.id || ''; this.load(); },
 async load() {
  this.setData({ loading: true, campus: null, error: '' });
  try {
   if (!this.id) { const result = await http.request('/public/campuses', { auth: false }); this.id = result.items[0] && result.items[0].campus_id; }
   if (!this.id) throw new Error('暂无公开校区');
   const campus = await http.request('/public/campuses/' + this.id, { auth: false }); this.setData({ campus });
  } catch (e) { this.setData({ error: e.message }); } finally { this.setData({ loading: false }); }
 },
 book() { require('../../utils/invitation').scan(); },
 call() { if (this.data.campus && this.data.campus.contact_phone) wx.makePhoneCall({ phoneNumber: this.data.campus.contact_phone }); }
});
