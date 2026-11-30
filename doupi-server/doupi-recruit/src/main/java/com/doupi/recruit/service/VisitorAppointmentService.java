package com.doupi.recruit.service;

import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.MiniIdentityMapper.Identity;
import com.doupi.recruit.mapper.VisitorAppointmentMapper;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VisitorAppointmentService {
    public record Result(int status,boolean replayed,Map<String,Object> data) {}
    private final MiniSessionService sessions;
    private final VisitorAppointmentMapper mapper;
    private final MiniIdentityMapper commands;
    private final MiniPublicService publicSite;
    private final com.doupi.recruit.mapper.RecruitInvitationMapper invitations;
    public VisitorAppointmentService(MiniSessionService sessions,VisitorAppointmentMapper mapper,
            MiniIdentityMapper commands,MiniPublicService publicSite,com.doupi.recruit.mapper.RecruitInvitationMapper invitations) {
        this.sessions=sessions;this.mapper=mapper;this.commands=commands;this.publicSite=publicSite;this.invitations=invitations;
    }
    private Identity actor() {
        Identity actor=sessions.externalIdentity();
        if(actor==null) throw problem(401,"请使用本人微信登录"); return actor;
    }
    @Transactional
    public Result create(Map<String,Object> body,String key) {
        Identity actor=actor();
        Map<String,Object> values=new LinkedHashMap<>();
        for(String field:List.of("parentName","studentName","studentGrade")) values.put(field,text(body,field,1,64));
        String phone=text(body,"parentPhone",11,16);
        if(!phone.matches("\\+?[0-9]{11,15}")) throw problem(422,"联系电话格式无效");
        String campus=text(body,"campusId",1,32),slot=text(body,"timeSlot",1,64),date=text(body,"visitDate",10,10);
        LocalDate visit;
        try { visit=LocalDate.parse(date); } catch(RuntimeException ex) { throw problem(422,"预约日期无效"); }
        String secret=proof(body),remark=body.get("remark")==null?"":text(body,"remark",0,500);
        values.putAll(Map.of("parentPhone",phone,"campusId",campus,"timeSlot",slot,"visitDate",date,"remark",remark));
        return command(actor.id(),"APPOINTMENT_CREATE",key,body,201,()->{
            String inviteKey=text(body,"inviteKey",32,32);
            if(!inviteKey.matches("[a-f0-9]{32}")) throw problem(422,"请重新扫描招生老师的有效二维码");
            Map<String,Object> invitation=invitations.active(inviteKey,campus);
            if(invitation==null||invitation.isEmpty()) throw problem(422,"招生二维码无效、已过期或不适用于该校区，请联系老师重新获取");
            values.put("invitation_id",invitation.get("invitation_id"));
            values.put("inviter_user_id",invitation.get("staff_user_id"));
            AppointmentRules rules=publicSite.rules();
            LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
            if(visit.isBefore(today)||visit.isAfter(today.plusDays(rules.openDaysAhead()))) throw problem(422,"日期不在开放预约范围");
            int quota=rules.quota(slot); if(quota==0) throw problem(422,"该时段未开放预约");
            Map<String,Object> c=mapper.lockCampus(campus); if(c==null) throw problem(404,"校区未开放预约");
            if(mapper.activeIds(campus,date,slot).size()>=quota) throw problem(409,"该时段预约已满，请选择其他时段");
            String status=rules.needAudit()?"PENDING":"APPROVED";
            values.putAll(Map.of("appointment_no","A"+UUID.randomUUID().toString().replace("-","").substring(0,28),
                    "identity",actor.id(),"proof_hash",digest(secret),"openid",actor.subjectId(),"status",status,
                    "campus_name",c.get("campus_name"),"key",key,"actor","IDENTITY:"+actor.id(),"payload_hash",hash(body)));
            values.put("check_in_code",status.equals("APPROVED")?UUID.randomUUID().toString().replace("-",""):null);
            mapper.insert(values); long id=((Number)values.get("appointment_id")).longValue();
            mapper.audit(id,actor.id(),"CREATE",null,status,"本人提交访校预约");
            mapper.notifyVisitor(id,actor.id(),"预约已登记",rules.needAudit()?"请在本人预约查看确认结果，待确认不代表已安排接待。":"请在本人预约查看到校安排。");
            return id;
        });
    }
    public Map<String,Object> mine() {
        long identity=actor().id(); return Map.of("items",mapper.mine(identity).stream().map(this::view).toList());
    }
    public Map<String,Object> detail(long id) { return view(required(mapper.owned(id,actor().id(),false))); }
    public Map<String,Object> query(Map<String,Object> body) {
        long identity=actor().id(); String no=text(body,"appointmentNo",1,32); proof(body);
        Map<String,Object> row=required(mapper.byNumber(no,identity)); verifyProof(row,body); return view(row);
    }
    @Transactional
    public Result cancel(long id,Map<String,Object> body,String key) {
        long identity=actor().id(); proof(body); text(body,"appointmentNo",1,32);
        String reason=text(body,"reason",1,500); long version=version(body.get("expectedVersion"));
        Map<String,Object> payload=new TreeMap<>(body); payload.put("appointmentId",Long.toString(id));
        return command(identity,"APPOINTMENT_CANCEL",key,payload,200,()->{
            Map<String,Object> row=required(mapper.owned(id,identity,true)); verifyProof(row,body);
            String status=String.valueOf(row.get("status"));
            if(!List.of("PENDING","APPROVED").contains(status)) throw problem(409,"预约状态已变更，请刷新后查看");
            if(((Number)row.get("version")).longValue()!=version || mapper.cancel(id,identity,version,reason)!=1)
                throw problem(409,"预约已变更，请刷新后重试");
            mapper.audit(id,identity,"CANCEL",status,"CANCELLED",reason);
            mapper.notifyVisitor(id,identity,"预约已取消","原到校凭证已失效。"); return id;
        });
    }
    private Result command(long identity,String action,String key,Map<String,Object> payload,int status,Supplier<Long> write) {
        if(key==null || !key.matches("[A-Za-z0-9_-]{8,64}")) throw problem(422,"缺少有效的原请求幂等键");
        String scope="IDENTITY:"+identity,hash=hash(payload);
        commands.upsertCommand(scope,action,key,hash);
        var cmd=commands.lockCommand(scope,action,key);
        if(cmd==null) throw problem(503,"预约服务暂不可用");
        if(!hash.equals(cmd.hash())) throw problem(409,"该请求键已用于其他内容，请先核对原请求结果");
        boolean replay=cmd.result()!=null;
        long id=replay?Long.parseLong(JSON.parseObject(cmd.result()).getString("appointmentId")):write.get();
        // Store only the stable receipt, never an effective check-in credential or query proof.
        // Replays refresh current state so cancellation cannot resurrect an old credential.
        if(!replay) commands.finishCommand(cmd.id(),status,JSON.toJSONString(Map.of("appointmentId",Long.toString(id))));
        return new Result(status,replay,view(required(mapper.owned(id,identity,true))));
    }
    private static void verifyProof(Map<String,Object> row,Map<String,Object> body) {
        String secret=proof(body);
        if(!Objects.equals(row.get("appointment_no"),body.get("appointmentNo")) || row.get("public_access_token_hash")==null
                || !MessageDigest.isEqual(digest(secret).getBytes(StandardCharsets.US_ASCII),row.get("public_access_token_hash").toString().getBytes(StandardCharsets.US_ASCII)))
            throw problem(404,"预约不存在或凭证无效");
    }
    private static Map<String,Object> required(Map<String,Object> row) { if(row==null||row.isEmpty()) throw problem(404,"预约不存在或凭证无效"); return row; }
    Map<String,Object> view(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>();
        String[][] fields={{"appointment_id","appointmentId"},{"appointment_no","appointmentNo"},{"status","status"},
            {"student_name","studentName"},{"student_grade","studentGrade"},{"campus_id","campusId"},{"campus_name","campusName"},
            {"visit_date","visitDate"},{"time_slot","timeSlot"},{"version","version"},{"assigned_teacher_name","assignedTeacherName"},{"verified_at","verifiedAt"}};
        for(String[] f:fields) out.put(f[1],f[0].equals("appointment_id")||f[0].equals("campus_id")?Objects.toString(row.get(f[0]),null):row.get(f[0]));
        String phone=Objects.toString(row.get("parent_phone"),"");
        out.put("parentPhoneMasked",phone.length()>7?phone.substring(0,3)+"****"+phone.substring(phone.length()-4):"***");
        out.put("checkInCode","APPROVED".equals(row.get("status"))?row.get("check_in_code"):null);
        return out;
    }
    public static String hash(Map<String,Object> body) { return digest(JSON.toJSONString(new TreeMap<>(body))); }
    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static String proof(Map<String,Object> body) { String proof=text(body,"querySecret",43,128); if(!proof.matches("[A-Za-z0-9_-]{43,128}")) throw problem(422,"查询凭证格式无效"); return proof; }
    private static long version(Object value) {
        if(!(value instanceof Number)) throw problem(422,"缺少预约版本");
        try { long n=new java.math.BigDecimal(value.toString()).longValueExact(); if(n<0) throw new ArithmeticException(); return n; }
        catch(ArithmeticException e) { throw problem(422,"预约版本无效"); }
    }
    private static String text(Map<String,Object> body,String key,int min,int max) {
        Object value=body.get(key); if(!(value instanceof String s)||s.trim().length()<min||s.trim().length()>max) throw problem(422,"请检查预约信息："+key); return s.trim();
    }
    private static ServiceException problem(int code,String msg) { return new ServiceException(msg,code); }
}
