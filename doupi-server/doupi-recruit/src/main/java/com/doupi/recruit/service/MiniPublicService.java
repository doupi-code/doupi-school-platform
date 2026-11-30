package com.doupi.recruit.service;
import java.util.*;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.PublicContent;
import com.doupi.recruit.mapper.MiniPublicMapper;
import org.springframework.stereotype.Service;
@Service
public class MiniPublicService {
    private final MiniPublicMapper mapper;
    public MiniPublicService(MiniPublicMapper mapper) { this.mapper=mapper; }
    public List<Map<String,Object>> banners() {
        return mapper.banners().stream().map(row -> {Map<String,Object> out=new HashMap<>(row);out.put("banner_id",row.get("banner_id").toString());out.put("image_url",PublicContent.media(row.get("image_url")));return out;}).toList();
    }
    public AppointmentRules rules() { return AppointmentRules.parse(mapper.config("basic_config"),mapper.config("time_slots")); }
    public Map<String,Object> campuses() { return Map.of("items",mapper.campuses().stream().map(this::clean).toList()); }
    public Map<String,Object> campus(String id) {
        if(id==null || !id.matches("[A-Za-z0-9_-]{1,32}")) throw new ServiceException("校区不存在",404);
        Map<String,Object> row=mapper.campus(id); if(row==null||row.isEmpty()) throw new ServiceException("校区不存在",404); return clean(row);
    }
    private Map<String,Object> clean(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>(row);
        out.put("campus_id",String.valueOf(row.get("campus_id")));
        out.put("cover_image",PublicContent.media(row.get("cover_image")));
        for(String k:List.of("summary","intro")) if(out.containsKey(k)) out.put(k,PublicContent.text(out.get(k)));
        return out;
    }
}
