package com.company.project.module.moderation.support;

import com.company.project.module.moderation.exception.ReportException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class ReportQuotaPrincipalFilter extends OncePerRequestFilter {
    private final ReportQuotaAdmission admission;
    private final ObjectMapper json;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !admission.active() || !ReportQuotaRequestFilter.reportPath(
                request.getServletPath().isEmpty() ? request.getRequestURI() : request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Long actor) {
            try {
                admission.bindCurrent(actor);
            } catch (ReportException failure) {
                ReportQuotaRequestFilter.reject(response, failure, json);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
