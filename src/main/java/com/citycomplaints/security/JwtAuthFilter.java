package com.citycomplaints.security;

import java.io.IOException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.citycomplaints.domain.TenantContext;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * JWT Bearer token filter — mirrors Python's get_current_tenant dependency.
 *
 * Extracts the Authorization: Bearer <token> header, decodes it via
 * JwtService, and stores the TenantContext in TenantContextHolder (ThreadLocal)
 * so service classes can access it without explicit parameter threading.
 *
 * Clears the context after the request to prevent leaking between virtual
 * thread reuse scenarios.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length());
        TenantContext ctx = jwtService.decode(token);

        if (ctx == null) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Could not validate credentials\"}");
            return;
        }

        TenantContextHolder.set(ctx);
        // Set Spring Security authentication so @PreAuthorize / security rules apply
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
            ctx, null, List.of()
        );
        SecurityContextHolder.getContext().setAuthentication(auth);

        log.debug("auth_ok tenant={}", ctx.getSub());

        try {
            chain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
            SecurityContextHolder.clearContext();
        }
    }
}
