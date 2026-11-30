package com.doupi.recruit.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;
public interface RecruitLegacyWriteMapper {
    Map<String,Object> lock(@Param("id") long id);
    List<Long> idsByCode(@Param("code") String code);
    int campusAllowed(@Param("campus") String campus,@Param("departments") Set<String> departments);
    int transition(Map<String,Object> command);
    void audit(Map<String,Object> command);
}
