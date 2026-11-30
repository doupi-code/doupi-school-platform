package com.doupi.recruit.mapper;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
public interface RecruitInvitationMapper {
    Map<String,Object> active(@Param("key") String key,@Param("campus") String campus);
    Map<String,Object> current(@Param("user") long user);
    Map<String,Object> owned(@Param("id") long id,@Param("user") long user);
    void revoke(@Param("user") long user);
    void insert(Map<String,Object> row);
}
