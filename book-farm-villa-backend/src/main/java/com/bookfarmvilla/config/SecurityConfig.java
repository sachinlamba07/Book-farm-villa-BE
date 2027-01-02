package com.bookfarmvilla.config;

import com.bookfarmvilla.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Instant;
import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final UserRepository userRepository;

    @Value("${app.cors.allowed-origins}")
    private List<String> allowedOrigins;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter, UserRepository userRepository) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.userRepository = userRepository;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Missing or expired token -> 401 JSON, so the admin panel can redirect to
                // login.
                .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(401);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.getWriter().write("{\"timestamp\":\"" + Instant.now()
                            + "\",\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Authentication required\",\"path\":\""
                            + request.getRequestURI() + "\"}");
                }))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // Auth (register is further gated by app.auth.public-registration-enabled)
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register",
                                "/api/auth/listing-partner/signup",
                                "/api/auth/listing-partner/forgot-password")
                        .permitAll()
                        // Public Listing Partner Police Verification request letter PDF
                        .requestMatchers(HttpMethod.GET,
                                "/api/public/listing-partner/police-verification-letter.pdf")
                        .permitAll()
                        // Public website coupon validation (no creator earning % exposed)
                        .requestMatchers(HttpMethod.POST, "/api/public/coupons/validate")
                        .permitAll()
                        // Mobile app OTP login (demo OTP until WhatsApp OTP is connected)
                        .requestMatchers(HttpMethod.POST, "/api/mobile/auth/check-user",
                                "/api/mobile/auth/otp/request", "/api/mobile/auth/otp/verify")
                        .permitAll()

                        // Public website features
                        .requestMatchers(HttpMethod.POST, "/api/ai/chat").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/uptime").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/uptime").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/properties/**", "/api/v2/properties/**",
                                "/api/vendors/**", "/api/amenities/**", "/api/v1/blogs/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/reviews/property/**", "/api/reviews/vendor/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/reviews/submit", "/api/review-uploads/signature")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/leads", "/api/partners").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/reservations", "/api/reservations/quote").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/referral/submit", "/api/referrals/submit").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/referral/banner", "/api/referral/strategy", "/api/referral/policy")
                        .permitAll()

                        // Docs and health
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")

                        // Everything else needs a login; @PreAuthorize then checks the role.
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new MustChangePasswordFilter(userRepository), JwtAuthFilter.class);

        return http.build();
    }

    private CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> cleanOrigins = allowedOrigins == null ? List.of()
                : allowedOrigins.stream()
                        .filter(origin -> origin != null && !origin.isBlank())
                        .map(origin -> origin.trim().replaceAll("/+$", ""))
                        .distinct()
                        .toList();

        configuration.setAllowedOrigins(cleanOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}