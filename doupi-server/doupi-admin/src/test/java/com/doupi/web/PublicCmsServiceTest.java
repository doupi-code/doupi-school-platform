package com.doupi.web;
import com.doupi.cms.mapper.PublicCmsMapper;
import com.doupi.cms.service.PublicCmsService;
import com.doupi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class PublicCmsServiceTest {
    @Test void configAndMediaAreExplicitPublicProjections() {
        var mapper=mock(PublicCmsMapper.class);
        when(mapper.config()).thenReturn(List.of(Map.of("config_key","site_name","config_value","学校"),Map.of("config_key","internal_password","config_value","hidden")));
        var service=new PublicCmsService(mapper);
        assertFalse(service.site().toString().contains("hidden"));
        when(mapper.article(1)).thenReturn(new HashMap<>(Map.of("article_id",1L,"title","公开内容","content","<script>hidden()</script><p>正文</p>","cover_url","/profile/private.docx")));
        var row=service.article(1);
        assertEquals("1",row.get("articleId")); assertEquals("正文",row.get("content")); assertEquals("",row.get("coverUrl"));
    }
    @Test void missingDraftAndFuturePublicationHaveSameNotFound() {
        var service=new PublicCmsService(mock(PublicCmsMapper.class));
        assertEquals(404,assertThrows(ServiceException.class,()->service.article(8)).getCode());
        assertEquals(404,assertThrows(ServiceException.class,()->service.page("missing")).getCode());
    }
    @Test void cursorOnlyAppearsWhenAnotherPageExists() {
        var mapper=mock(PublicCmsMapper.class); var service=new PublicCmsService(mapper);
        when(mapper.articles("updates",0,3)).thenReturn(List.of(Map.of("article_id",9L),Map.of("article_id",8L),Map.of("article_id",7L)));
        assertEquals("8",service.articles("updates",0,2).get("nextAfterId"));
        when(mapper.articles("updates",0,3)).thenReturn(List.of(Map.of("article_id",9L)));
        assertNull(service.articles("updates",0,2).get("nextAfterId"));
    }
    @Test void legacyPagePreservesRendererContractWithoutInternalFields() {
        var mapper=mock(PublicCmsMapper.class); var service=new PublicCmsService(mapper);
        when(mapper.page("/about/introduction")).thenReturn(Map.of("page_id",1L,"page_slug","/about/introduction","page_name","学校介绍","published_revision",2));
        when(mapper.sections(1L,2)).thenReturn(List.of(Map.of("section_id",3L,"section_type","hero","section_name","介绍",
                "content_data","{\"slogan\":\"学校标语\",\"internalPhone\":\"hidden\"}")));
        var result=service.legacyPage("/about/introduction");
        assertTrue(result.containsKey("page"));
        assertTrue(result.toString().contains("sectionType=hero"));
        assertTrue(result.toString().contains("学校标语"));
        assertFalse(result.toString().contains("hidden"));
    }
}
