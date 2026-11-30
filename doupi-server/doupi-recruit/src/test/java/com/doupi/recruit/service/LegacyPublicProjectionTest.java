package com.doupi.recruit.service;
import java.util.*;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.handler.impl.*;
import com.doupi.recruit.mapper.MiniPublicMapper;
import com.doupi.cms.service.PublicCmsService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class LegacyPublicProjectionTest {
    final MiniPublicMapper mapper=mock(MiniPublicMapper.class);
    final MiniPublicService site=new MiniPublicService(mapper);
    @Test void oldCampusCannotInventAnUnpublishedCampus() {
        var handler=new CampusHandler(site);
        assertEquals(404,assertThrows(ServiceException.class,()->handler.handle(Map.of(),null)).getCode());
    }
    @Test void oldMetadataAndConfigCannotInventCapacity() {
        assertEquals(503,assertThrows(ServiceException.class,()->new AppointmentMetaHandler(site).handle(Map.of(),null)).getCode());
        assertEquals(503,assertThrows(ServiceException.class,()->new ConfigHandler(site,mock(PublicCmsService.class)).handle(Map.of("_current_action","config.getTimeSlots"),null)).getCode());
    }
    @Test void oldCampusReturnsSafeMediaAndTextProjection() {
        when(mapper.campus("default")).thenReturn(Map.of("campus_id","default","intro","<script>secret()</script><p>School</p>","cover_image","/profile/private.jpg"));
        var result=(Map<?,?>)new CampusHandler(site).handle(Map.of(),null);
        assertEquals("",result.get("coverImage"));assertEquals("School",result.get("intro"));
    }
}
