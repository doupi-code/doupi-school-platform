package com.doupi.recruit.handler.impl;
import java.util.*;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.MiniPublicService;
import org.springframework.stereotype.Component;
@Component
public class AppointmentMetaHandler extends AbstractWxActionHandler {
    private final MiniPublicService site;
    public AppointmentMetaHandler(MiniPublicService site) {this.site=site;}
    public List<String> getActions() {return List.of("appointment.meta");}
    public boolean isAuthRequired() {return false;}
    public Object handle(Map<String,Object> payload,LoginUser user) {
        Map<String,Object> result=new HashMap<>(site.rules().publicView());result.put("campusList",site.campuses().get("items"));return result;
    }
}
