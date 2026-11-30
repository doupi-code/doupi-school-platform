package com.doupi.recruit.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;
public interface MiniPublicMapper {
    List<Map<String,Object>> banners();
    String config(@Param("key") String key);
    List<Map<String,Object>> campuses();
    Map<String,Object> campus(@Param("id") String id);
}
