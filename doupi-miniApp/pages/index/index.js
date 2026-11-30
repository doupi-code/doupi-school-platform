const http = require('../../utils/http');
const { syncCustomTabBarSelected } = require('../../utils/tabBarSync');
Page({
  data: { loading: true, error: '', site: {}, campuses: [], articles: [], next: null, kind: 'updates', moreBusy: false },
  onShow() { syncCustomTabBarSelected(); this.load(); },
  async load() {
    this.setData({ loading: true, error: '', site: {}, campuses: [], articles: [], next: null });
    try {
      const [site, campuses, articles] = await Promise.all([http.request('/public/site', { auth: false }), http.request('/public/campuses', { auth: false }), http.request('/public/articles', { auth: false, body: { kind: this.data.kind, limit: 10 } })]);
      this.setData({ site: site.config, campuses: campuses.items, articles: articles.items, next: articles.nextAfterId });
    } catch (e) { this.setData({ error: e.message || '公开信息暂时无法加载，请稍后重试' }); }
    finally { this.setData({ loading: false }); }
  },
  kind(e) { this.setData({ kind: e.currentTarget.dataset.kind }); this.load(); },
  async more() {
    if (!this.data.next || this.data.moreBusy) return;
    this.setData({ moreBusy: true });
    try { const r = await http.request('/public/articles', { auth: false, body: { kind: this.data.kind, limit: 10, afterId: this.data.next } }); this.setData({ articles: this.data.articles.concat(r.items), next: r.nextAfterId }); }
    catch (e) { this.setData({ error: e.message }); }
    finally { this.setData({ moreBusy: false }); }
  },
  campus(e) { wx.navigateTo({ url: '/pages/campus-detail/campus-detail?id=' + encodeURIComponent(e.currentTarget.dataset.id) }); },
  article(e) { wx.navigateTo({ url: '/pages/article-detail/article-detail?id=' + e.currentTarget.dataset.id }); },
  create() { require('../../utils/invitation').scan(); },
  mine() { wx.navigateTo({ url: '/pages/appointment-list/appointment-list' }); },
  onPullDownRefresh() { this.load().finally(() => wx.stopPullDownRefresh()); }
});
