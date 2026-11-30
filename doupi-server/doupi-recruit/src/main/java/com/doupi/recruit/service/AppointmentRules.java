package com.doupi.recruit.service;

import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import java.math.BigDecimal;
import java.util.*;

/** Validated school rules. Never invent availability when configuration is missing. */
public record AppointmentRules(int openDaysAhead, boolean needAudit, List<Slot> timeSlots) {
    public record Slot(String name, int maxQuota) {}
    public static AppointmentRules parse(String basic, String slots) {
        try {
            Map<?,?> b=JSON.parseObject(basic,Map.class);
            int days=integer(b.get("openDaysAhead"),60);
            if (!(b.get("needAudit") instanceof Boolean audit)) throw new IllegalArgumentException();
            List<?> input=JSON.parseArray(slots);
            if (input==null || input.isEmpty() || input.size()>50) throw new IllegalArgumentException();
            Set<String> names=new HashSet<>(); List<Slot> out=new ArrayList<>();
            for (Object value:input) {
                if (!(value instanceof Map<?,?> s) || !(s.get("name") instanceof String name)
                        || name.isBlank() || name.length()>64 || !names.add(name.trim())) throw new IllegalArgumentException();
                out.add(new Slot(name.trim(),integer(s.get("maxQuota"),100000)));
            }
            return new AppointmentRules(days,audit,List.copyOf(out));
        } catch (RuntimeException e) { throw new ServiceException("学校预约规则尚未正确配置，请联系学校",503); }
    }
    private static int integer(Object value,int max) {
        if (!(value instanceof Number)) throw new IllegalArgumentException();
        int n=new BigDecimal(value.toString()).intValueExact();
        if(n<1||n>max) throw new IllegalArgumentException(); return n;
    }
    public int quota(String name) { return timeSlots.stream().filter(s->s.name().equals(name)).mapToInt(Slot::maxQuota).findFirst().orElse(0); }
    public Map<String,Object> publicView() {
        return Map.of("openDaysAhead",openDaysAhead,"needAudit",needAudit,"timeSlots",
                timeSlots.stream().map(s->Map.of("name",s.name(),"maxQuota",s.maxQuota())).toList());
    }
}
