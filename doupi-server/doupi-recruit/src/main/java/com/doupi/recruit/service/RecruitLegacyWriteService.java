package com.doupi.recruit.service;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.mapper.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Temporary adapter for the existing staff UI; never permits generic appointment replacement. */
@Service
public class RecruitLegacyWriteService {
    private final MiniSessionService sessions;
    private final RecruitLegacyWriteMapper mapper;
    private final VisitorAppointmentMapper notices;
    public RecruitLegacyWriteService(MiniSessionService sessions,RecruitLegacyWriteMapper mapper,VisitorAppointmentMapper notices) {this.sessions=sessions;this.mapper=mapper;this.notices=notices;}
    public LoginUser staff(String permission) {
        LoginUser actor=sessions.current();
        if(actor==null) throw error(401,"请使用有效学校员工账号");
        if(!actor.getPermissions().contains("*:*:*")&&!actor.getPermissions().contains(permission)) throw error(403,"无此办理权限");
        return actor;
    }
    public void scope(LoginUser actor,String permission,Map<String,Object> row) {
        if(actor.getUser().isAdmin()||actor.getPermissions().contains("*:*:*")) return;
        if(Objects.equals(Objects.toString(row.get("assigned_teacher_user_id"),""),actor.getUserId().toString())) return;
        if(mapper.campusAllowed(Objects.toString(row.get("campus_id"),""),sessions.scopeDeptIds(actor.getUser(),permission))==0) throw error(403,"无该校区或预约的办理权限");
    }
    public Map<String,Object> readScope(String permission) {
        LoginUser actor=staff(permission);
        return Map.of("staffUser",actor.getUserId(),"allCampuses",actor.getUser().isAdmin()||actor.getPermissions().contains("*:*:*"),
            "scopeDepartments",sessions.scopeDeptIds(actor.getUser(),permission));
    }
    public void requireRead(long id,String permission) {
        LoginUser actor=staff(permission);scope(actor,permission,required(mapper.lock(id)));
    }
    @Transactional
    public int update(DoupiRecruitAppointment request) {
        String permission="recruit:appointment:edit"; LoginUser actor=staff(permission);
        if(request.getAppointmentId()==null) throw error(422,"缺少预约编号");
        Map<String,Object> row=required(mapper.lock(request.getAppointmentId()));scope(actor,permission,row);
        unchanged(row,"parent_name",request.getParentName());unchanged(row,"parent_phone",request.getParentPhone());
        unchanged(row,"student_name",request.getStudentName());unchanged(row,"student_grade",request.getStudentGrade());
        unchanged(row,"student_gender",request.getStudentGender());unchanged(row,"current_school",request.getCurrentSchool());
        unchanged(row,"campus_id",request.getCampusId());unchanged(row,"campus_name",request.getCampusName());
        unchanged(row,"visit_date",request.getVisitDate());unchanged(row,"time_slot",request.getTimeSlot());
        unchanged(row,"openid",request.getOpenid());unchanged(row,"check_in_code",request.getCheckInCode());
        unchanged(row,"appointment_no",request.getAppointmentNo());unchanged(row,"teacher_id",request.getTeacherId());
        unchanged(row,"teacher_name",request.getTeacherName());unchanged(row,"remark",request.getRemark());
        String before=Objects.toString(row.get("status"),"");String after=request.getStatus()==null?before:request.getStatus();
        String reason=request.getAuditRemark()==null?"学校办理预约":request.getAuditRemark().trim();
        if(reason.length()>500) throw error(422,"备注过长");
        if(before.equals(after) && Objects.equals(Objects.toString(row.get("audit_remark"),""),reason)) return 1;
        String action;
        if("PENDING".equals(before)&&"APPROVED".equals(after)) action="CONFIRM";
        else if(List.of("PENDING","APPROVED").contains(before)&&"CANCELLED".equals(after)) action="CANCEL";
        else if(before.equals(after)) action="REMARK";
        else throw error(409,"预约状态已变更，不允许该操作");
        write(actor,row,action,after,reason);return 1;
    }
    @Transactional
    public boolean verify(String code) {
        LoginUser actor=staff("recruit:verify:edit");
        if(code==null||!code.matches("[A-Za-z0-9_-]{6,64}")) throw error(422,"到校凭证格式无效");
        List<Long> ids=mapper.idsByCode(code);if(ids.size()!=1) throw error(404,"到校凭证不存在或有歧义，请人工核实");
        Map<String,Object> row=required(mapper.lock(ids.get(0)));scope(actor,"recruit:verify:edit",row);
        if(!Objects.equals(code,row.get("check_in_code"))) throw error(409,"凭证已失效");
        if(!LocalDate.now(ZoneId.of("Asia/Shanghai")).toString().equals(Objects.toString(row.get("visit_date"),""))) throw error(409,"仅可核销当日到访预约");
        if("VERIFIED".equals(row.get("status"))) return true;
        if(!"APPROVED".equals(row.get("status"))) throw error(409,"预约未确认或已取消，不能核销");
        write(actor,row,"VERIFY","VERIFIED","学校现场核验到校");return true;
    }
    private void write(LoginUser actor,Map<String,Object> row,String action,String after,String reason) {
        Map<String,Object> command=new HashMap<>();
        long id=((Number)row.get("appointment_id")).longValue();
        command.putAll(Map.of("id",id,"user",actor.getUserId(),"name",Objects.toString(actor.getUser().getNickName(),"学校接待员"),
            "before",row.get("status"),"after",after,"version",row.get("version"),"action",action,"reason",reason,
            "code",UUID.randomUUID().toString().replace("-","")));
        if(mapper.transition(command)!=1) throw error(409,"预约已变更，请刷新");
        mapper.audit(command);
        if(row.get("visitor_identity_id") instanceof Number identity && !Objects.equals(row.get("status"),after))
            notices.notifyVisitor(id,identity.longValue(),"预约状态更新","请在本人预约详情查看学校办理结果。");
    }
    private static void unchanged(Map<String,Object> row,String key,Object input) {
        if(input!=null&&!Objects.toString(input,"").equals(Objects.toString(row.get(key),""))) throw error(422,"该旧入口不能修改预约身份、资料、校区、日期或接待归属，请使用专用办理流程");
    }
    private static Map<String,Object> required(Map<String,Object> row) {if(row==null||row.isEmpty()) throw error(404,"预约不存在");return row;}
    private static ServiceException error(int code,String message) {return new ServiceException(message,code);}
}
