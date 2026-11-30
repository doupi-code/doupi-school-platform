package com.doupi.recruit.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;
public interface VisitorAppointmentMapper {
    Map<String,Object> lockCampus(@Param("id") String id);
    List<Long> activeIds(@Param("campus") String campus,@Param("date") String date,@Param("slot") String slot);
    void insert(Map<String,Object> row);
    List<Map<String,Object>> mine(@Param("identity") long identity);
    Map<String,Object> owned(@Param("id") long id,@Param("identity") long identity,@Param("lock") boolean lock);
    Map<String,Object> byNumber(@Param("no") String no,@Param("identity") long identity);
    int cancel(@Param("id") long id,@Param("identity") long identity,@Param("version") long version,@Param("reason") String reason);
    void audit(@Param("id") long id,@Param("identity") long identity,@Param("action") String action,@Param("before") String before,@Param("after") String after,@Param("reason") String reason);
    void notifyVisitor(@Param("id") long id,@Param("identity") long identity,@Param("title") String title,@Param("content") String content);
}
