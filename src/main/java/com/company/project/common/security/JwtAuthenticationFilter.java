package com.company.project.common.security;

import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.company.project.module.user.enums.PlatformRole;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Accepts Bearer ACCESS tokens only. Any invalid token is ignored here
 * (context stays empty); protected endpoints then answer 401 through
 * the authentication entry point, public ones pass through untouched.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String token = extractBearer(request);
        if (token != null) {
            try {
                var claims = jwtTokenProvider.parseToken(token);
                if ("ACCESS".equals(claims.get("type", String.class))) {
                    Long userId = Long.valueOf(claims.getSubject());
                    userRepository.findById(userId)
                            .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                            .ifPresent(user -> {
                                var authentication = new UsernamePasswordAuthenticationToken(
                                        user.getId(), null, user.getPlatformRole() == PlatformRole.PLATFORM_ADMIN
                                                && user.isEmailVerified()
                                                ? List.of(new SimpleGrantedAuthority("ROLE_PLATFORM_ADMIN")) : List.of());
                                authentication.setDetails(
                                        new WebAuthenticationDetailsSource().buildDetails(request));
                                SecurityContextHolder.getContext().setAuthentication(authentication);
                            });
                }
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }

    private String extractBearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }
}

