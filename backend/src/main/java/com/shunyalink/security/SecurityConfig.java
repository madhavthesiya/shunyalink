package com.shunyalink.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;

    @Value("${app.allowed-origin:http://localhost:3000}")
    private String allowedOrigin;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthFilter) {
        this.jwtAuthFilter = jwtAuthFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())     // Off here: JwtAuthenticationFilter does it, by requiring a header with session cookies (ADR 0054)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)) // No sessions
                .authorizeHttpRequests(auth -> auth
                        // Public endpoints
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/{shortId}").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/{shortId}").permitAll() // link checkers, which would call it broken
                        .requestMatchers(HttpMethod.POST, "/api/v1/url/shorten").permitAll()
                        // Only the aggregate landing-page counters are public; per-link stats are owner-only
                        .requestMatchers(HttpMethod.GET, "/api/v1/url/stats/public").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/url/qr/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/url/resolve/**").permitAll()
                        // Visitors report links without an account (plan PR 10); limited per network address
                        .requestMatchers(HttpMethod.POST, "/api/v1/report/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/portfolio/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/profile/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/profile/settings").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/profile/**").permitAll()
                        .requestMatchers("/swagger-ui/**", "/v3/api-docs/**", "/actuator/health", "/actuator/health/**").permitAll() // liveness: Render's check
                        .requestMatchers(HttpMethod.GET, "/actuator/info").permitAll()
                        // Everything else needs auth
                        .anyRequest().authenticated()
                )
                // Missing/invalid token is "not authenticated" (401), not "forbidden" (403)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        
        // Split allowedOrigin by comma and add each to allowed origins
        if (allowedOrigin != null && !allowedOrigin.isEmpty()) {
            String[] origins = allowedOrigin.split(",");
            for (String origin : origins) {
                config.addAllowedOrigin(origin.trim());
            }
        }
        
        // Always allow local development origins
        config.addAllowedOrigin("http://localhost:3000");
        config.addAllowedOrigin("http://localhost:5173");
        config.addAllowedOrigin("http://localhost");
        
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true); // Recommended for JWT/Cookie flows
        config.setExposedHeaders(List.of("WWW-Authenticate")); // the page renews a session whose access ran out (ADR 0054)
        config.setMaxAge(3600L);
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
