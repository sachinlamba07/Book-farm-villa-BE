package com.bookfarmvilla.config;

import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

/**
 * Live DB-backed guard for temporary passwords: while a user's
 * {@code mustChangePassword} flag is true, EVERY authenticated endpoint is
 * blocked (403) EXCEPT:
 *   - GET  /api/mobile/listing-partner/profile
 *   - POST /api/mobile/listing-partner/change-password
 * Public endpoints (login, forgot-password, public PDF) remain reachable
 * even if a client sends a stale Bearer header.
 *
 * Because this checks the database directly, previously issued tokens are
 * also immediately restricted the moment an Admin issues a temporary password.
 */
public class MustChangePasswordFilter extends OncePerRequestFilter {

    static final String PROFILE_PATH = "/api/mobile/listing-partner/profile";
    static final String CHANGE_PASSWORD_PATH = "/api/mobile/listing-partner/change-password";
    static final String PROMO_PROFILE_PATH = "/api/mobile/promo-partner/profile";
    static final String PROMO_CHANGE_PASSWORD_PATH = "/api/mobile/promo-partner/change-password";

    private final UserRepository userRepository;

    public MustChangePasswordFilter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            filterChain.doFilter(request, response);
            return;
        }

        if (isAllowedWhileMustChange(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String userId = auth.getName();
        boolean mustChange = userRepository.findById(userId)
                .map(User::isMustChangePassword)
                .orElse(false);

        if (mustChange) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            String path = request.getRequestURI().replace("\"", "");
            response.getWriter().write("{\"timestamp\":\"" + Instant.now()
                    + "\",\"status\":403,\"error\":\"Password Change Required\""
                    + ",\"message\":\"Please change your temporary password before continuing.\""
                    + ",\"path\":\"" + path + "\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isAllowedWhileMustChange(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        if ("GET".equalsIgnoreCase(method)
                && (PROFILE_PATH.equals(uri) || PROMO_PROFILE_PATH.equals(uri))) {
            return true;
        }
        if ("POST".equalsIgnoreCase(method)
                && (CHANGE_PASSWORD_PATH.equals(uri) || PROMO_CHANGE_PASSWORD_PATH.equals(uri))) {
            return true;
        }
        if ("POST".equalsIgnoreCase(method)
                && ("/api/auth/login".equals(uri)
                || "/api/auth/listing-partner/forgot-password".equals(uri)
                || "/api/public/coupons/validate".equals(uri))) {
            return true;
        }
        return "GET".equalsIgnoreCase(method) && uri.startsWith("/api/public/");
    }
}
