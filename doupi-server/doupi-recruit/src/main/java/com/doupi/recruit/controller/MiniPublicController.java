package com.doupi.recruit.controller;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.service.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1")
public class MiniPublicController {
    private final MiniPublicService publicSite;
    private final VisitorAppointmentService appointments;
    private final RecruitInvitationService invitations;
    private final MiniSessionService sessions;
    private final RedisTemplate<Object,Object> redis;
    private final RedisScript<Long> limitScript;
    public MiniPublicController(MiniPublicService publicSite,VisitorAppointmentService appointments,
            MiniSessionService sessions,RedisTemplate<Object,Object> redis,RedisScript<Long> limitScript,RecruitInvitationService invitations) {
        this.publicSite=publicSite;this.appointments=appointments;this.sessions=sessions;this.redis=redis;this.limitScript=limitScript;this.invitations=invitations;
    }
    @GetMapping("/public/campuses") public ResponseEntity<ApiV1Response> campuses() { return reply(200,false,publicSite.campuses()); }
    @GetMapping("/public/campuses/{id}") public ResponseEntity<ApiV1Response> campus(@PathVariable String id) { return reply(200,false,publicSite.campus(id)); }
    @GetMapping("/public/appointment-rules") public ResponseEntity<ApiV1Response> rules() { return reply(200,false,publicSite.rules().publicView()); }
    @GetMapping("/staff/appointment-invitation") public ResponseEntity<ApiV1Response> invitation() { return reply(200,false,invitations.current()); }
    @PostMapping("/staff/appointment-invitation") public ResponseEntity<ApiV1Response> invitation(@RequestBody Map<String,Object> body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        var actor=sessions.current();if(actor==null) throw new ServiceException("请使用有效学校员工账号",401);
        limit("STAFF:"+actor.getUserId()); var result=invitations.rotate(Objects.toString(body.get("campusId"),""),key);
        return reply(200,result.replayed(),result.data());
    }
    @PostMapping("/public/appointments") public ResponseEntity<ApiV1Response> create(@RequestBody Map<String,Object> body,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        limit(); return result(appointments.create(body,key));
    }
    @GetMapping("/visitor/appointments") public ResponseEntity<ApiV1Response> mine() { return reply(200,false,appointments.mine()); }
    @GetMapping("/visitor/appointments/{id}") public ResponseEntity<ApiV1Response> detail(@PathVariable long id) { return reply(200,false,appointments.detail(id)); }
    @PostMapping("/public/appointments/query") public ResponseEntity<ApiV1Response> query(@RequestBody Map<String,Object> body) { limit(); return reply(200,false,appointments.query(body)); }
    @PostMapping("/public/appointments/{id}/cancel") public ResponseEntity<ApiV1Response> cancel(@PathVariable long id,@RequestBody Map<String,Object> body,@RequestHeader(value="Idempotency-Key",required=false) String key) { limit(); return result(appointments.cancel(id,body,key)); }
    private void limit() {
        var identity=sessions.externalIdentity(); if(identity==null) throw new ServiceException("请先登录",401);
        limit("IDENTITY:"+identity.id());
    }
    private void limit(String actor) {
        Long count=redis.execute(limitScript,List.of("mini:booking:"+actor),60,60);
        if(count==null) throw new ServiceException("预约服务暂不可用",503);
        if(count>60) throw new ServiceException("操作频繁，请稍后重试",429);
    }
    @ExceptionHandler(ServiceException.class) public ResponseEntity<ApiV1Response> problem(ServiceException e) {
        int status=e.getCode()==null?422:e.getCode(); return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ApiV1Response.of(status,e.getMessage(),null));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class}) public ResponseEntity<ApiV1Response> invalid() { return problem(new ServiceException("请求参数无效",400)); }
    @ExceptionHandler(DataAccessException.class) public ResponseEntity<ApiV1Response> unavailable() { return problem(new ServiceException("预约服务暂不可用，请保留原请求稍后重试",503)); }
    private ResponseEntity<ApiV1Response> result(VisitorAppointmentService.Result r) { return reply(r.status(),r.replayed(),r.data()); }
    private ResponseEntity<ApiV1Response> reply(int status,boolean replayed,Object data) { return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new ApiV1Response(0,"ok",UUID.randomUUID().toString(),replayed,data)); }
}
