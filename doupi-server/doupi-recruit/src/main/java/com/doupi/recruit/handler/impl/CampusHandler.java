package com.doupi.recruit.handler.impl;
import java.util.*;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.MiniPublicService;
import org.springframework.stereotype.Component;
@Component
public class CampusHandler extends AbstractWxActionHandler {
    private final MiniPublicService site;
    public CampusHandler(MiniPublicService site) {this.site=site;}
    public List<String> getActions() {return List.of("campus.summary","campus.detail","campus.adminDetail");}
    public boolean isAuthRequired() {return false;}
    public Object handle(Map<String,Object> payload,LoginUser user) {return legacy(site.campus(Objects.toString(payload.get("campusId"),"default")));}
    static Map<String,Object> legacy(Map<String,Object> row) {
        Map<String,Object> out=new HashMap<>(row);
        for(var pair:Map.of("campus_id","campusId","campus_name","name","contact_phone","contactPhone","cover_image","coverImage").entrySet())
            if(row.containsKey(pair.getKey())) out.put(pair.getValue(),row.get(pair.getKey()));
        out.put("published",true);return out;
    }
}
