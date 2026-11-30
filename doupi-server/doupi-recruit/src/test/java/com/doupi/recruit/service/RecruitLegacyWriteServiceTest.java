package com.doupi.recruit.service;
import com.doupi.common.core.domain.entity.SysUser;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.mapper.RecruitLegacyWriteMapper;
import com.doupi.recruit.mapper.VisitorAppointmentMapper;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class RecruitLegacyWriteServiceTest {
    final MiniSessionService sessions=mock(MiniSessionService.class);
    final RecruitLegacyWriteMapper mapper=mock(RecruitLegacyWriteMapper.class);
    final VisitorAppointmentMapper notices=mock(VisitorAppointmentMapper.class);
    final RecruitLegacyWriteService service=new RecruitLegacyWriteService(sessions,mapper,notices);
    void actor(String permission) {
        var user=new SysUser(42L); user.setNickName("测试接待员");
        when(sessions.current()).thenReturn(new LoginUser(42L,5L,user,Set.of(permission)));
        when(sessions.scopeDeptIds(user,permission)).thenReturn(Set.of("5"));
    }
    Map<String,Object> row(String status) {
        return new HashMap<>(Map.of("appointment_id",9L,"status",status,"campus_id","test","visit_date",LocalDate.now(ZoneId.of("Asia/Shanghai")).toString(),"version",0L,"check_in_code","synthetic","assigned_teacher_user_id",42L));
    }
    @Test void unauthorizedOrOutOfScopeCannotConfirm() {
        var req=new DoupiRecruitAppointment();req.setAppointmentId(9L);req.setStatus("APPROVED");
        assertThrows(ServiceException.class,()->service.update(req));
        actor("recruit:appointment:edit"); var row=row("PENDING");row.remove("assigned_teacher_user_id");when(mapper.lock(9L)).thenReturn(row);
        assertEquals(403,assertThrows(ServiceException.class,()->service.update(req)).getCode());
        verify(mapper,never()).transition(anyMap());
    }
    @Test void confirmedAppointmentCannotBeMovedToAnotherDate() {
        actor("recruit:appointment:edit");when(mapper.lock(9L)).thenReturn(row("APPROVED"));
        var req=new DoupiRecruitAppointment();req.setAppointmentId(9L);req.setVisitDate("2099-01-01");
        assertEquals(422,assertThrows(ServiceException.class,()->service.update(req)).getCode());
        verify(mapper,never()).transition(anyMap());
    }
    @Test void approvedSameDayVisitCanBeVerifiedWithRootVersionAndAudit() {
        actor("recruit:verify:edit");when(mapper.idsByCode("synthetic")).thenReturn(List.of(9L));when(mapper.lock(9L)).thenReturn(row("APPROVED"));when(mapper.transition(anyMap())).thenReturn(1);
        assertTrue(service.verify("synthetic"));verify(mapper).audit(anyMap());
    }
    @Test void futureVisitAndCancelledVisitCannotBeVerified() {
        actor("recruit:verify:edit");when(mapper.idsByCode("synthetic")).thenReturn(List.of(9L));
        var future=row("APPROVED");future.put("visit_date","2099-01-01");when(mapper.lock(9L)).thenReturn(future);
        assertThrows(ServiceException.class,()->service.verify("synthetic"));
        when(mapper.lock(9L)).thenReturn(row("CANCELLED"));assertThrows(ServiceException.class,()->service.verify("synthetic"));
        verify(mapper,never()).transition(anyMap());
    }
}
