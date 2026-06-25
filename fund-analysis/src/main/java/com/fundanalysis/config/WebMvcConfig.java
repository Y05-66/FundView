package com.fundanalysis.config;

import com.fundanalysis.api.interceptor.AuthInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置
 * <p>配置跨域（CORS）、静态资源映射和认证拦截器。</p>
 *
 * <ul>
 *   <li>CORS：允许前端开发服务器（默认 localhost:3000）跨域访问 /api/** 接口</li>
 *   <li>静态资源：将 /uploads/** 路径映射到本地文件上传目录</li>
 *   <li>认证拦截器：对 /api/** 路径启用 JWT 认证，排除公开接口（基金查询、排行、市场数据等）</li>
 * </ul>
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    @Value("${file.upload.base-dir:./uploads}")
    private String uploadBaseDir;

    @Value("${cors.allowed-origins:http://localhost:3000}")
    private String allowedOrigins;

    /**
     * 配置跨域资源共享（CORS）
     * <p>允许前端域名通过 /api/** 路径访问后端接口，支持凭据传递。</p>
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns(allowedOrigins.split(","))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }

    /**
     * 配置静态资源映射
     * <p>将 /uploads/** 请求映射到本地文件上传目录，用于访问用户上传的图片等文件。</p>
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 将 /uploads/** 路径映射到本地上传目录
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:" + uploadBaseDir + "/");
    }

    /**
     * 配置认证拦截器
     * <p>对 /api/** 路径启用 JWT 认证，排除公开接口和 Swagger 文档路径。</p>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/v1/auth/login",
                        "/api/v1/auth/register",
                        "/api/v1/funds/**",
                        "/api/v1/funds/search",
                        "/api/v1/analysis/**",
                        "/api/v1/rankings/**",
                        "/api/v1/market/**",
                        "/api/v1/ai/chat",
                        "/api/v1/ai/chat/stream",
                        "/api/v1/ai/models/status",
                        // Admin 只读接口（公开）
                        "/api/v1/admin/stock-logo/**",
                        "/api/v1/admin/sectors/**",
                        "/api/v1/admin/sectors/performance",
                        "/api/v1/admin/classification",
                        "/api/v1/admin/categories",
                        "/api/v1/admin/themes",
                        "/api/v1/admin/statistics",
                        "/api/v1/admin/collect/status",
                        // Admin 写入接口需要认证: collect/*, redis/*, classify, tag-sectors, clear-stale-data
                        "/doc.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**"
                );
    }
}
