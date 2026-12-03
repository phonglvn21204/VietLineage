package com.company.project.module.website.support;

import com.company.project.common.security.CustomAuthenticationEntryPoint;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

@RequiredArgsConstructor
public class WebsiteGuestAuthenticationGuard extends OncePerRequestFilter {
    private final CustomAuthenticationEntryPoint entryPoint;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !("GET".equals(request.getMethod()) && path.matches("/api/v1/public/clan-websites/[^/]+(?:/posts(?:/[^/]+(?:/media/[^/]+/download)?)?|/events|/albums(?:/[^/]+)?|/trees(?:/[^/]+(?:/graph|/members/[^/]+))?)?")
                || "POST".equals(request.getMethod()) && path.matches("/api/v1/public/clan-websites/[^/]+/access"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        List<String> headers = Collections.list(request.getHeaders("Authorization"));
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!headers.isEmpty() && (headers.size() != 1 || !headers.get(0).startsWith("Bearer ")
                || auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Long))) {
            SecurityContextHolder.clearContext();
            entryPoint.commence(request, response, new BadCredentialsException("Invalid authentication"));
            return;
        }
        chain.doFilter(request, response);
    }
}
