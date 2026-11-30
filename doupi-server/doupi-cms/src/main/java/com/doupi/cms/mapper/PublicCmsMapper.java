package com.doupi.cms.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;
public interface PublicCmsMapper {
    List<Map<String,Object>> config();
    String global(@Param("category") String category);
    List<Map<String,Object>> articles(@Param("kind") String kind,@Param("after") long after,@Param("limit") int limit);
    Map<String,Object> article(@Param("id") long id);
    Map<String,Object> page(@Param("slug") String slug);
    List<Map<String,Object>> sections(@Param("id") long id,@Param("revision") int revision);
    void publishArticle(@Param("id") long id,@Param("user") long user);
    void invalidatePage(@Param("id") long id);
    void publishPage(@Param("id") long id,@Param("user") long user);
    void alignSections(@Param("id") long id);
}
