package com.supermariohackathon.participant.auth.security;

import com.supermariohackathon.participant.auth.application.ParticipantSessionCookie;
import com.supermariohackathon.participant.auth.application.ParticipantSessionService;
import com.supermariohackathon.security.ParticipantPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class ParticipantSessionAuthenticationFilter extends OncePerRequestFilter {

    private final ParticipantSessionService sessionService;

    public ParticipantSessionAuthenticationFilter(ParticipantSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String rawToken = resolveToken(request);
            if (rawToken != null) {
                Optional<ParticipantPrincipal> principal = sessionService.authenticate(rawToken);
                principal.ifPresent(value -> {
                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            value, null, List.of(new SimpleGrantedAuthority("ROLE_PARTICIPANT")));
                    SecurityContext context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(authentication);
                    SecurityContextHolder.setContext(context);
                });
            }
        }
        filterChain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (ParticipantSessionCookie.COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
