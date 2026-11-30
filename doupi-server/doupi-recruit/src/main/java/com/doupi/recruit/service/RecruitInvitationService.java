package com.doupi.recruit.service;
import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.mapper.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class RecruitInvitationService {
    public record Result(boolean replayed,Map<String,Object> data) {}
    private static final String PERMISSION="recruit:appointment:invite";
    private final RecruitLegacyWriteService staff;
    private final RecruitInvitationMapper mapper;
    private final MiniIdentityMapper commands;
    private final MiniPublicService campuses;
    public RecruitInvitationService(RecruitLegacyWriteService staff,RecruitInvitationMapper mapper,MiniIdentityMapper commands,MiniPublicService campuses) {this.staff=staff;this.mapper=mapper;this.commands=commands;this.campuses=campuses;}
    public Map<String,Object> current() { var actor=staff.staff(PERMISSION); var row=mapper.current(actor.getUserId());return row==null?Map.of():view(row); }
    @Transactional
    public Result rotate(String campus,String key) {
        var actor=staff.staff(PERMISSION);
        if(campus==null||!campus.matches("[A-Za-z0-9_-]{1,32}")||key==null||!key.matches("[A-Za-z0-9_-]{8,64}")) throw new ServiceException("校区或原请求键无效",422);
        String scope="STAFF:"+actor.getUserId(), action="APPOINTMENT_INVITATION",hash=VisitorAppointmentService.hash(Map.of("campusId",campus));
        commands.upsertCommand(scope,action,key,hash);var command=commands.lockCommand(scope,action,key);
        if(!hash.equals(command.hash())) throw new ServiceException("该请求键已用于其他校区",409);
        if(command.result()!=null) return new Result(true,view(mapper.owned(Long.parseLong(JSON.parseObject(command.result()).getString("invitationId")),actor.getUserId())));
        campuses.campus(campus);staff.scope(actor,PERMISSION,Map.of("campus_id",campus));
        if(commands.lockActiveStaff(actor.getUserId())==null) throw new ServiceException("员工账号已失效",401);
        mapper.revoke(actor.getUserId());
        Map<String,Object> row=new HashMap<>(Map.of("user",actor.getUserId(),"campus",campus,"key",UUID.randomUUID().toString().replace("-","")));
        mapper.insert(row);long id=((Number)row.get("invitation_id")).longValue();
        commands.finishCommand(command.id(),200,JSON.toJSONString(Map.of("invitationId",Long.toString(id))));
        return new Result(false,view(mapper.owned(id,actor.getUserId())));
    }
    private Map<String,Object> view(Map<String,Object> row) {
        if(row==null||row.isEmpty()) return Map.of();
        return Map.of("invitationId",row.get("invitation_id").toString(),"campusId",row.get("campus_id"),"inviteKey",row.get("invite_key"),"status",row.get("status"),"expiresAt",row.get("expires_at"));
    }
}
