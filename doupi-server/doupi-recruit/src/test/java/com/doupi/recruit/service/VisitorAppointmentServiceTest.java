package com.doupi.recruit.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.mapper.MiniIdentityMapper;
import com.doupi.recruit.mapper.VisitorAppointmentMapper;
import com.doupi.recruit.mapper.RecruitInvitationMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VisitorAppointmentServiceTest {
    private final MiniSessionService sessions=mock(MiniSessionService.class);
    private final VisitorAppointmentMapper mapper=mock(VisitorAppointmentMapper.class);
    private final MiniIdentityMapper commands=mock(MiniIdentityMapper.class);
    private final MiniPublicService publicSite=mock(MiniPublicService.class);
    private final RecruitInvitationMapper invitations=mock(RecruitInvitationMapper.class);
    private final VisitorAppointmentService service=new VisitorAppointmentService(sessions,mapper,commands,publicSite,invitations);
    private void signedIn() { when(sessions.externalIdentity()).thenReturn(new MiniIdentityMapper.Identity(7L,null,"VISITOR",null,"app","subject",null)); }
    private Map<String,Object> body() {
        return Map.of("parentName","测试家长","parentPhone","13800000000","studentName","测试学生","studentGrade","高一",
                "campusId","test","visitDate",LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(1).toString(),
                "timeSlot","上午","querySecret","a".repeat(43),"inviteKey","b".repeat(32));
    }
    @Test void missingIdentityCannotReadOrCreate() {
        assertEquals(401,assertThrows(ServiceException.class,()->service.mine()).getCode());
        assertThrows(ServiceException.class,()->service.create(body(),"test-key-0001"));
        verifyNoInteractions(mapper,commands);
    }
    @Test void wrongOwnerGetsSameNotFound() {
        signedIn(); when(mapper.owned(1L,7L,false)).thenReturn(null);
        assertEquals(404,assertThrows(ServiceException.class,()->service.detail(1L)).getCode());
    }
    @Test void fullSlotDoesNotInsertBusinessFacts() {
        signedIn();
        when(invitations.active("b".repeat(32),"test")).thenReturn(Map.of("invitation_id",1L,"staff_user_id",2L));
        when(commands.lockCommand(anyString(),anyString(),anyString())).thenAnswer(i->new MiniIdentityMapper.Command(1L,VisitorAppointmentService.hash(body()),null));
        when(publicSite.rules()).thenReturn(AppointmentRules.parse("{\"openDaysAhead\":14,\"needAudit\":true}","[{\"name\":\"上午\",\"maxQuota\":1}]"));
        when(mapper.lockCampus("test")).thenReturn(Map.of("campus_id","test","campus_name","测试校区"));
        when(mapper.activeIds(eq("test"),anyString(),eq("上午"))).thenReturn(List.of(9L));
        assertEquals(409,assertThrows(ServiceException.class,()->service.create(body(),"test-key-0001")).getCode());
        verify(mapper,never()).insert(anyMap()); verify(mapper,never()).audit(anyLong(),anyLong(),anyString(),any(),anyString(),anyString());
    }
    @Test void replayDoesNotInsertAndRefreshesRevokedCredential() {
        signedIn();
        when(commands.lockCommand(anyString(),anyString(),anyString())).thenReturn(new MiniIdentityMapper.Command(1L,VisitorAppointmentService.hash(body()),"{\"appointmentId\":\"9\"}"));
        when(mapper.owned(9L,7L,true)).thenReturn(new HashMap<>(Map.of("appointment_id",9L,"appointment_no","A9","status","CANCELLED","version",1L,"check_in_code","stale")));
        var result=service.create(body(),"test-key-0001");
        assertTrue(result.replayed()); assertNull(result.data().get("checkInCode"));
        verify(mapper,never()).insert(anyMap()); verifyNoInteractions(publicSite,invitations);
    }
    @Test void changedPayloadConflictsBeforeBusinessWork() {
        signedIn(); when(commands.lockCommand(anyString(),anyString(),anyString())).thenReturn(new MiniIdentityMapper.Command(1L,"other",null));
        assertEquals(409,assertThrows(ServiceException.class,()->service.create(body(),"test-key-0001")).getCode());
        verifyNoInteractions(mapper,publicSite);
    }
    @Test void missingOrRevokedInvitationCannotReserve() {
        signedIn();
        for(boolean absent: List.of(false,true)) {
            Map<String,Object> input=new HashMap<>(body());if(absent) input.remove("inviteKey");
            when(commands.lockCommand(anyString(),anyString(),anyString())).thenReturn(new MiniIdentityMapper.Command(1L,VisitorAppointmentService.hash(input),null));
            assertEquals(422,assertThrows(ServiceException.class,()->service.create(input,"test-key-0001")).getCode());
        }
        verifyNoInteractions(publicSite,mapper);
    }
}
