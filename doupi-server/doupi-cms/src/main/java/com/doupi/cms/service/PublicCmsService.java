package com.doupi.cms.service;
import com.alibaba.fastjson2.JSON;
import com.doupi.cms.mapper.PublicCmsMapper;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.PublicContent;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class PublicCmsService {
    private static final Set<String> SITE_KEYS=Set.of("site_name","site_name_en","slogan","subtitle","address","hotlines","office_hours","icp","privacy_policy","privacy_version","user_agreement");
    private static final Set<String> TYPES=Set.of("hero","results","intro","reasons","stories","faculty","campus","news","rich_text","faq");
    private static final Set<String> CONTENT_KEYS=Set.of("title","subtitle","text","content","description","summary","name","label","value","question","answer","caption","items","cards","paragraphs","image","imageUrl","coverUrl","url",
            "slogan","kicker","ctaText","noteYear","noteText","desc","n","t","d","from","to","quote","school","tag","statCampus","html","id");
    private static final Set<String> GLOBAL_KEYS=Set.of("brand","nav","cta","name","nameEn","mark","title","desc","slug","path","children","address","admissionsLine","hotlines","icp","icpUrl","policeBeian","policeBeianUrl","copyright","buttonText","kicker","slogan");
    private final PublicCmsMapper mapper;
    public PublicCmsService(PublicCmsMapper mapper) { this.mapper=mapper; }
    public Map<String,Object> site() {
        Map<String,Object> config=new LinkedHashMap<>();
        for(var row:mapper.config()) if(SITE_KEYS.contains(row.get("config_key"))) config.put(row.get("config_key").toString(),PublicContent.text(row.get("config_value")));
        return Map.of("config",config);
    }
    public Map<String,Object> articles(String kind,long after,int limit) {
        if(!Set.of("updates","notices").contains(kind)||after<0||limit<1||limit>50) throw new ServiceException("资讯查询参数无效",422);
        var rows=mapper.articles(kind,after,limit+1); boolean more=rows.size()>limit;
        var items=rows.stream().limit(limit).map(this::articleView).toList();
        Map<String,Object> out=new LinkedHashMap<>(); out.put("items",items);
        out.put("nextAfterId",more?items.get(items.size()-1).get("articleId"):null); return out;
    }
    public Map<String,Object> article(long id) { var row=mapper.article(id); if(row==null||row.isEmpty()) throw new ServiceException("资讯不存在",404); return articleView(row); }
    private Map<String,Object> articleView(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>();
        for(String key:List.of("title","kind","category","summary","revision")) out.put(key,row.get(key));
        out.put("articleId",String.valueOf(row.get("article_id"))); out.put("publishedAt",row.get("published_at"));
        if(row.get("published_at")!=null) out.put("publishedDate",java.time.Instant.parse(row.get("published_at").toString()).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString());
        out.put("coverUrl",PublicContent.media(row.get("cover_url")));
        if(row.containsKey("content")) out.put("content",PublicContent.text(row.get("content")));
        return out;
    }
    @Transactional(readOnly=true)
    public Map<String,Object> legacyPage(String slug) {
        Map<String,Object> value=page(slug);
        Map<String,Object> page=new LinkedHashMap<>();
        page.put("pageSlug",value.get("slug")); page.put("pageName",value.get("name"));
        page.put("seoTitle",value.get("seoTitle"));page.put("seoDescription",value.get("seoDescription"));
        List<Map<String,Object>> sections=new ArrayList<>();
        for(Object item:(List<?>)value.get("sections")) {
            Map<?,?> s=(Map<?,?>)item;
            sections.add(Map.of("sectionId",s.get("sectionId"),"sectionType",s.get("type"),"sectionName",s.get("name"),"isVisible",1,"contentData",s.get("content"),"content",s.get("content")));
        }
        return Map.of("page",page,"sections",sections,"header",global("header"),"footer",global("footer"));
    }
    public Object global(String category) {
        if(!Set.of("header","footer").contains(category)) throw new ServiceException("公开配置不存在",404);
        String json=mapper.global(category); if(json==null||json.isBlank()) return Map.of();
        try { return cleanGlobal(JSON.parse(json),0); } catch(RuntimeException e) { throw new ServiceException("公开布局暂不可用",503); }
    }
    private Object cleanGlobal(Object value,int depth) {
        if(depth>8) throw new IllegalArgumentException();
        if(value instanceof Map<?,?> map) {
            Map<String,Object> out=new LinkedHashMap<>();
            map.forEach((k,v)-> { if(GLOBAL_KEYS.contains(k)) out.put(k.toString(),Set.of("path","slug","icpUrl","policeBeianUrl").contains(k)?publicLink(v):cleanGlobal(v,depth+1)); });return out;
        }
        if(value instanceof List<?> list) return list.stream().limit(100).map(v->cleanGlobal(v,depth+1)).toList();
        return PublicContent.text(value);
    }
    private static String publicLink(Object value) {
        String s=Objects.toString(value,"");
        if(s.matches("/?[a-zA-Z0-9/_-]{0,150}") && !s.startsWith("//")) return s;
        if(s.equals("https://beian.miit.gov.cn/") || s.matches("https://beian\\.mps\\.gov\\.cn/(?:#/query/webSearch\\?code=[0-9]{1,30})?")) return s;
        return "";
    }
    @Transactional(readOnly=true)
    public Map<String,Object> page(String slug) {
        if(slug==null||!slug.matches("/?[a-z0-9/-]{0,100}")) throw new ServiceException("页面不存在",404);
        String path=slug.equals("home")||slug.equals("index")?"/":slug.startsWith("/")?slug:"/"+slug;
        var row=mapper.page(path); if(row==null||row.isEmpty()) throw new ServiceException("页面不存在",404);
        Map<String,Object> out=new LinkedHashMap<>(); out.put("slug",row.get("page_slug"));out.put("name",row.get("page_name"));
        out.put("seoTitle",row.get("seo_title"));out.put("seoDescription",row.get("seo_description"));out.put("revision",row.get("published_revision"));out.put("publishedAt",row.get("published_at"));
        List<Map<String,Object>> sections=new ArrayList<>();
        for(var section:mapper.sections(((Number)row.get("page_id")).longValue(),((Number)row.get("published_revision")).intValue())) {
            if(!TYPES.contains(section.get("section_type"))) continue;
            try { sections.add(Map.of("sectionId",String.valueOf(section.get("section_id")),"type",section.get("section_type"),
                    "name",Objects.toString(section.get("section_name"),""),"content",clean(JSON.parse(section.get("content_data").toString()),0))); }
            catch(RuntimeException e) { throw new ServiceException("公开页面内容暂不可用",503); }
        }
        out.put("sections",sections);return out;
    }
    private Object clean(Object value,int depth) {
        if(depth>8) throw new IllegalArgumentException();
        if(value instanceof Map<?,?> map) {
            Map<String,Object> out=new LinkedHashMap<>();
            map.forEach((k,v)-> { if(CONTENT_KEYS.contains(k)) out.put(k.toString(),Set.of("image","imageUrl","coverUrl","url").contains(k)?PublicContent.media(v):"to".equals(k)?publicLink(v):clean(v,depth+1)); }); return out;
        }
        if(value instanceof List<?> list) return list.stream().limit(200).map(v->clean(v,depth+1)).toList();
        if(value instanceof Number||value instanceof Boolean) return value;
        return PublicContent.text(value);
    }
}
