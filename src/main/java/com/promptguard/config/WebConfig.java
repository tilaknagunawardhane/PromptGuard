package com.promptguard.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * URL shortcuts for the dashboard. The dashboard itself is plain static files in
 * {@code src/main/resources/static/dashboard/}, which Spring Boot serves automatically.
 *
 * <pre>
 *   /             → redirect to /dashboard/
 *   /dashboard    → redirect to /dashboard/   (so relative links like "app.js" resolve correctly)
 *   /dashboard/   → shows /dashboard/index.html
 * </pre>
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/", "/dashboard/");
        registry.addRedirectViewController("/dashboard", "/dashboard/");
        registry.addViewController("/dashboard/").setViewName("forward:/dashboard/index.html");
    }
}
