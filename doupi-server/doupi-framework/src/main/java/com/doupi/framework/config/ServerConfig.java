package com.doupi.framework.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.doupi.common.utils.ServletUtils;
import com.doupi.common.utils.StringUtils;

/**
 * 服务相关配置
 * 
 * @author doupi
 */
@Component
public class ServerConfig
{
    /** 对外访问基础域名（可选配置，如 https://doupi.cloud；配置后上传文件统一返回该域名） */
    @Value("${doupi.public-url:}")
    private String publicUrl;

    /**
     * 获取完整的请求路径，包括：域名，端口，上下文访问路径
     * 
     * @return 服务地址
     */
    public String getUrl()
    {
        if (StringUtils.isNotEmpty(publicUrl))
        {
            return trimTrailingSlash(publicUrl.trim());
        }
        HttpServletRequest request = ServletUtils.getRequest();
        return getDomain(request);
    }

    public static String getDomain(HttpServletRequest request)
    {
        if (request == null)
        {
            return "";
        }
        String contextPath = request.getServletContext() != null ? request.getServletContext().getContextPath() : "";
        String forwardedProto = firstHeaderValue(request.getHeader("X-Forwarded-Proto"));
        String forwardedHost = firstHeaderValue(request.getHeader("X-Forwarded-Host"));
        if (StringUtils.isNotEmpty(forwardedHost))
        {
            String scheme = StringUtils.isNotEmpty(forwardedProto) ? forwardedProto : request.getScheme();
            if (isCanonicalHttpsHost(forwardedHost))
            {
                scheme = "https";
            }
            return trimTrailingSlash(scheme + "://" + forwardedHost + (contextPath != null ? contextPath : ""));
        }

        StringBuffer url = request.getRequestURL();
        String base = url.delete(url.length() - request.getRequestURI().length(), url.length())
                .append(contextPath != null ? contextPath : "")
                .toString();
        if (StringUtils.isNotEmpty(forwardedProto) && base.startsWith("http://") && "https".equalsIgnoreCase(forwardedProto))
        {
            base = "https://" + base.substring("http://".length());
        }
        else if (base.startsWith("http://doupi.cloud") || base.startsWith("http://www.doupi.cloud"))
        {
            base = "https://" + base.substring("http://".length());
        }
        return trimTrailingSlash(base);
    }

    private static String firstHeaderValue(String raw)
    {
        if (StringUtils.isEmpty(raw))
        {
            return "";
        }
        int commaIdx = raw.indexOf(',');
        return (commaIdx >= 0 ? raw.substring(0, commaIdx) : raw).trim();
    }

    private static boolean isCanonicalHttpsHost(String host)
    {
        String lower = host.toLowerCase();
        return "doupi.cloud".equals(lower) || "www.doupi.cloud".equals(lower);
    }

    private static String trimTrailingSlash(String value)
    {
        if (value == null)
        {
            return "";
        }
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/')
        {
            end--;
        }
        return value.substring(0, end);
    }
}
