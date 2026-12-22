package com.manacommunity.personalfinance.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = extractToken(request);
        if (token != null) {
            try {
                SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
                Claims claims = Jwts.parser()
                        .verifyWith(key)
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();

                Long userId = resolveUserId(claims);
                String email = claims.get("email", String.class);
                if (email == null) {
                    email = claims.getSubject();
                }

                if (userId != null) {
                    AuthenticatedUser principal = new AuthenticatedUser(userId, email);
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(principal, null, resolveAuthorities(claims));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (Exception ignored) {
                // Invalid token — proceed unauthenticated
            }
        }
        filterChain.doFilter(request, response);
    }

    private static Long resolveUserId(Claims claims) {
        Object raw = claims.get("userId");
        if (raw == null) raw = claims.get("uid");
        if (raw instanceof Number n) return n.longValue();
        if (raw instanceof String s && s.matches("\\d+")) return Long.parseLong(s);
        String sub = claims.getSubject();
        if (sub != null && sub.matches("\\d+")) return Long.parseLong(sub);
        return null;
    }

    private static List<SimpleGrantedAuthority> resolveAuthorities(Claims claims) {
        List<SimpleGrantedAuthority> list = new ArrayList<>();
        Object roles = claims.get("roles");
        if (roles instanceof Collection<?> col) {
            for (Object r : col) {
                if (r != null && !r.toString().isBlank()) {
                    String s = r.toString().trim().toUpperCase();
                    list.add(new SimpleGrantedAuthority(s.startsWith("ROLE_") ? s : "ROLE_" + s));
                }
            }
        }
        Object single = claims.get("role");
        if (single != null && !single.toString().isBlank()) {
            String s = single.toString().trim().toUpperCase();
            SimpleGrantedAuthority ga = new SimpleGrantedAuthority(s.startsWith("ROLE_") ? s : "ROLE_" + s);
            if (!list.contains(ga)) list.add(ga);
        }
        return list;
    }

    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }
}
