const http = require('../../utils/http');
Page({ data: { article: null, loading: true, error: '' },
 onLoad(options) { this.id = options.id; this.load(); },
 async load() { this.setData({ article: null, loading: true, error: '' }); try {
  if (!/^[1-9][0-9]*$/.test(String(this.id))) throw new Error('资讯编号无效');
  const article = await http.request('/public/articles/' + this.id, { auth: false });
  const published = article.publishedAt ? new Date(new Date(article.publishedAt).getTime() + 8 * 3600000).toISOString().slice(0, 16).replace('T', ' ') : '';
  this.setData({ article, published });
 } catch (e) { this.setData({ error: e.message }); } finally { this.setData({ loading: false }); } }
});
