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
     * <p>
     * 游客模式：对 /api/** 路径启用 JWT 认证，浏览类公开接口（基金数据、排行、行情、
     * 分析、板块、Swagger 文档等）无需登录即可访问；个人化/高级功能接口
     * （自选、组合、模拟交易、预警、AI 助手、个人中心等）必须登录。
     * </p>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        // 登录、注册（公开）
                        "/api/v1/auth/login",
                        "/api/v1/auth/register",
                        // 基金数据浏览（公开）
                        "/api/v1/funds/**",
                        "/api/v1/funds/search",
                        // 分析类（公开）
                        "/api/v1/analysis/**",
                        // 排行类（公开）
                        "/api/v1/rankings/**",
                        // 市场行情类（公开）：指数、温度计、美股、行业轮动、大宗
                        "/api/v1/market/**",
                        // 基金经理信息（公开）
                        "/api/v1/managers/**",
                        // Admin 只读数据接口（公开）：板块、分类、主题、统计等
                        "/api/v1/admin/stock-logo/**",
                        "/api/v1/admin/sectors/**",
                        "/api/v1/admin/sectors/performance",
                        "/api/v1/admin/classification",
                        "/api/v1/admin/categories",
                        "/api/v1/admin/fund/hot-search-keywords",
                        "/api/v1/admin/themes",
                        "/api/v1/admin/statistics",
                        "/api/v1/admin/collect/status",
                        // Admin 公开配置接口（前端展示配置，无需登录）
                        "/api/v1/admin/config/**",
                        // Swagger 文档
                        "/doc.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**"
                );
    }
}