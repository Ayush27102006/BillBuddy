package com.billbuddy.config;

import org.springframework.context.annotation.Configuration;

import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * MVC tweaks:
 * <ul>
 *   <li>{@code /} serves the dashboard (or the login page, which then redirects).</li>
 *   <li>Only same-origin browser requests are needed.</li>
 * </ul>
 * The frontend itself is served as static files from {@code src/main/resources/static},
 * so one {@code mvn spring-boot:run} boots the whole product.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("forward:/dashboard.html");
    }
}
