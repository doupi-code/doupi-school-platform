package com.doupi.recruit.controller;
import org.junit.jupiter.api.Test;
import java.util.*;
import com.doupi.recruit.handler.*;
import com.doupi.recruit.service.MiniSessionService;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class LegacyBookingBoundaryTest {
    @Test void retiredBookingActionsCannotInvokeLegacyHandlers() {
        for(String action:List.of("appointment.create","appointment.queryByPhone","appointment.list","appointment.detail","appointment.cancel")) {
            WxActionHandlerRegistry registry=mock(WxActionHandlerRegistry.class);
            var controller=new DoupiWxDispatcherController(registry,mock(MiniSessionService.class));
            assertEquals(410,controller.dispatchV1(Map.of("action",action,"payload",Map.of())).getStatusCode().value());
            verifyNoInteractions(registry);
        }
    }
}
