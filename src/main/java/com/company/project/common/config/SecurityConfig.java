package com.company.project.common.config;

import com.company.project.common.security.CustomAccessDeniedHandler;
import com.company.project.common.security.CustomAuthenticationEntryPoint;
import com.company.project.common.security.JwtAuthenticationFilter;
import com.company.project.module.website.support.WebsiteGuestAuthenticationGuard;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPrincipalFilter;
import com.company.project.module.moderation.support.ReportQuotaRequestFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    private final ReportQuotaAdmission reportQuotaAdmission;
    private final ObjectMapper json;

    @Value("${spring.h2.console.enabled:false}")
    private boolean h2ConsoleEnabled;

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.POST,
                            "/api/v1/auth/register",
                            "/api/v1/auth/login",
                            "/api/v1/auth/google",
                            "/api/v1/auth/google/link",
                            "/api/v1/auth/refresh",
                            "/api/v1/auth/logout",
                            "/api/v1/auth/forgot-password",
                            "/api/v1/auth/verify-reset-otp",
                            "/api/v1/auth/reset-password",
                            "/api/v1/auth/verify-email",
                            "/api/v1/auth/resend-verification-otp").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/public/profiles/*").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/public/clan-websites/*",
                            "/api/v1/public/clan-websites/*/trees",
                            "/api/v1/public/clan-websites/*/trees/*/graph",
                            "/api/v1/public/clan-websites/*/trees/*/members/*",
                            "/api/v1/public/clan-websites/*/events",
                            "/api/v1/public/clan-websites/*/albums",
                            "/api/v1/public/clan-websites/*/albums/*",
                            "/api/v1/public/clan-websites/*/posts",
                            "/api/v1/public/clan-websites/*/posts/*",
                            "/api/v1/public/clan-websites/*/posts/*/media/*/download").permitAll();
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/public/clan-websites/*/access").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn").permitAll();
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/integrations/sepay/ipn",
                            "/api/v1/integrations/sepay/bank-events",
                            "/api/v1/subscriptions/payments/sepay/ipn").permitAll();
                    auth.requestMatchers("/swagger-ui/**", "/swagger-ui.html",
                            "/v3/api-docs/**").permitAll();
                    auth.requestMatchers("/actuator/health", "/actuator/info").permitAll();
                    if (h2ConsoleEnabled) {
                        auth.requestMatchers("/h2-console/**").permitAll();
                    }
                    auth.requestMatchers("/api/v1/admin/**").hasRole("PLATFORM_ADMIN");
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new ReportQuotaRequestFilter(reportQuotaAdmission, json), JwtAuthenticationFilter.class)
                .addFilterAfter(new ReportQuotaPrincipalFilter(reportQuotaAdmission, json), JwtAuthenticationFilter.class)
                .addFilterAfter(new WebsiteGuestAuthenticationGuard(authenticationEntryPoint), JwtAuthenticationFilter.class);
        return http.build();
    }
}

