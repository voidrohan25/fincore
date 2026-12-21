package com.fincore.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        String tokenParam = request.getParameter("token");
        String rawToken = null;
        if (header != null && header.startsWith("Bearer ")) {
            rawToken = header.substring(7);
        } else if (tokenParam != null && !tokenParam.isBlank()) {
            rawToken = tokenParam;
        }

        if (rawToken != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                JwtService.JwtClaims claims = jwtService.parseAndVerify(rawToken);
                var auth = new UsernamePasswordAuthenticationToken(
                        claims,
                        null,
                        List.of(new SimpleGrantedAuthority(claims.role())));
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (Exception ignored) {
                // Invalid or expired token leaves SecurityContext unauthenticated
            }
        }
        chain.doFilter(request, response);
    }
}
