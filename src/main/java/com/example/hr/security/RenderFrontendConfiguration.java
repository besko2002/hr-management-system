package com.example.hr.security;

import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Serves the bundled React UI on the same origin as the API in the Render image. */
@Configuration
@Profile("render")
class RenderFrontendConfiguration implements WebMvcConfigurer {

    private static final List<String> PAGES = List.of(
            "/", "/login", "/change-password", "/leave", "/attendance", "/payslips",
            "/org-chart", "/profile", "/403", "/team", "/approvals", "/team/calendar",
            "/team/today", "/employees", "/employees/new", "/employees/{id:[0-9a-fA-F-]+}",
            "/employees/{id:[0-9a-fA-F-]+}/attendance", "/departments", "/holidays",
            "/leave-overview", "/payroll", "/payroll/{runId:[0-9a-fA-F-]+}", "/reports",
            "/security-events");

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        for (String page : PAGES) {
            registry.addViewController(page).setViewName("forward:/index.html");
        }
    }

    @Bean
    @Order(10)
    SecurityFilterChain renderFrontendSecurity(HttpSecurity http) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        var publicPaths = new ArrayList<>(PAGES);
        publicPaths.addAll(List.of("/index.html", "/assets/**", "/favicon.ico"));
        List<RequestMatcher> matchers = new ArrayList<>();
        for (String path : publicPaths) {
            matchers.add(paths.matcher(HttpMethod.GET, path));
            matchers.add(paths.matcher(HttpMethod.HEAD, path));
        }

        return http
                .securityMatcher(new OrRequestMatcher(matchers))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(
                        "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; "
                                + "font-src 'self'; connect-src 'self'; object-src 'none'; "
                                + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'")))
                .build();
    }
}
