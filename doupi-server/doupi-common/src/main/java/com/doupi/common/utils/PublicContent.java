package com.doupi.common.utils;
import java.net.URI;
/** Public media must have been copied to the school's independently published directory. */
public final class PublicContent {
    private PublicContent() {}
    public static String media(Object value) {
        if (!(value instanceof String s) || s.isBlank()) return "";
        try {
            URI u=URI.create(s);
            if (u.getRawQuery()!=null || u.getRawFragment()!=null || u.getUserInfo()!=null || u.getPort()!=-1) return "";
            if (u.isAbsolute() && (!"https".equals(u.getScheme()) || !"doupi.cloud".equals(u.getHost()))) return "";
            if (!u.isAbsolute() && (u.getRawAuthority()!=null || !s.startsWith("/"))) return "";
            String path=u.getPath();
            if(path==null || path.contains("..") || path.contains("\\") || !path.startsWith("/public-assets/")) return "";
            return u.isAbsolute()?s:"https://doupi.cloud"+s;
        } catch (IllegalArgumentException e) { return ""; }
    }
    public static String text(Object value) {
        return value==null?"":value.toString().replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>","")
                .replaceAll("<[^>]*>","");
    }
}
