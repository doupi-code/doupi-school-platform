package com.doupi.recruit.handler.impl;
import java.util.*;
import com.doupi.common.core.domain.model.LoginUser;
import com.doupi.recruit.handler.AbstractWxActionHandler;
import com.doupi.recruit.service.MiniPublicService;
import com.doupi.cms.service.PublicCmsService;
import org.springframework.stereotype.Component;
@Component
public class ConfigHandler extends AbstractWxActionHandler {
    private final MiniPublicService site;
    private final PublicCmsService cms;
    public ConfigHandler(MiniPublicService site,PublicCmsService cms) {this.site=site;this.cms=cms;}
    public List<String> getActions() {return List.of("config.listBanner","config.getTimeSlots","config.getCampusList","config.getBasicConfig","config.summary","about.summary");}
    public boolean isAuthRequired() {return false;}
    @SuppressWarnings("unchecked")
    public Object handle(Map<String,Object> payload,LoginUser user) {
        String action=Objects.toString(payload.get("_current_action"),"");
        if("config.listBanner".equals(action)) return site.banners();
        if("config.getTimeSlots".equals(action)) return Map.of("timeSlots",site.rules().publicView().get("timeSlots"));
        if("config.getCampusList".equals(action)) return Map.of("campusList",site.campuses().get("items"));
        Map<String,Object> config=(Map<String,Object>)cms.site().get("config");
        if("about.summary".equals(action)) {
            var items=(List<Map<String,Object>>)site.campuses().get("items");
            Map<String,Object> campus=items.isEmpty()?Map.of():CampusHandler.legacy(site.campus(items.get(0).get("campus_id").toString()));
            return Map.of("campus",campus,"appName",config.getOrDefault("site_name",""),"aboutConfig",Map.of());
        }
        Map<String,Object> result=new HashMap<>(config);
        result.put("privacyPolicy",config.getOrDefault("privacy_policy",""));result.put("userAgreement",config.getOrDefault("user_agreement",""));
        if("config.getBasicConfig".equals(action)) result.putAll(site.rules().publicView());
        return result;
    }
}
