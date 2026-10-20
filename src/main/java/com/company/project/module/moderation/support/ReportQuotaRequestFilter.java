package com.company.project.module.moderation.support;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.moderation.exception.ReportException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Slf4j
@RequiredArgsConstructor
public class ReportQuotaRequestFilter extends OncePerRequestFilter {
    private final ReportQuotaAdmission admission;
    private final ObjectMapper json;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !admission.active() || !reportPath(request.getServletPath().isEmpty() ? request.getRequestURI() : request.getServletPath());
    }

    static boolean reportPath(String path) {
        return path.matches("/api/v1/(reports(?:/.*)?|clans/[^/]+/reports(?:/.*)?)");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ReportQuotaAdmission.Ticket ticket;
        try {
            ticket = admission.begin(!"GET".equals(request.getMethod()), request.getRemoteAddr());
        } catch (ReportException failure) {
            reject(response, failure, json);
            return;
        }
        admission.enter(ticket);
        try {
            chain.doFilter(request, response);
        } finally {
            admission.leave();
            if (!request.isAsyncStarted()) {
                try {
                    admission.complete(ticket);
                } catch (ReportException failure) {
                    // Do not reclaim on a timer or rewrite a response already produced by the domain.
                    log.warn("Report permit retained: completion store unavailable");
                }
            } else {
                log.warn("Report permit retained: asynchronous completion is not supported");
            }
        }
    }

    static void reject(HttpServletResponse response, ReportException failure, ObjectMapper json) throws IOException {
        response.setStatus(failure.getHttpStatus().value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        ApiResponse<Void> body = ApiResponse.error(failure.getHttpStatus().value(), failure.getMessage());
        body.setErrorCode(failure.getErrorCode());
        json.writeValue(response.getOutputStream(), body);
    }
}
