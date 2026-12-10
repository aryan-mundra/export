package com.bnpp.export.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.regex.Pattern;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        // The API explorer page and the copy of the frontend it shows (static files, no data).
                        .requestMatchers(HttpMethod.GET, "/", "/backend-guide.html", "/flows.js", "/app/**", "/img/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/format-templates/*/approve",
                                "/api/format-templates/*/reject", "/api/format-templates/*/request-changes").hasRole("APPROVER")
                        .requestMatchers(HttpMethod.POST, "/api/subscribers/*/approve-endpoint").hasRole("APPROVER")
                        // A List Owner only reviews: approve, reject, request changes, and read what those screens show.
                        // Everything else (building lists, exports, sends, subscribers, history) is for a List Manager.
                        .anyRequest().access((authentication, context) -> {
                            Authentication user = authentication.get();
                            boolean signedIn = user != null && user.isAuthenticated() && !(user instanceof AnonymousAuthenticationToken);
                            return new AuthorizationDecision(signedIn && (!isOwner(user) || ownerMayCall(context.getRequest())));
                        }))
                .csrf(csrf -> csrf.disable())
                // The API explorer (/) shows the application in a frame of the same origin; other sites still cannot frame it.
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .securityContext(context -> context.securityContextRepository(securityContextRepository()))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                write(response, HttpServletResponse.SC_UNAUTHORIZED, "Sign in required"))
                        .accessDeniedHandler((request, response, exception) ->
                                write(response, HttpServletResponse.SC_FORBIDDEN, isOwner(SecurityContextHolder.getContext().getAuthentication())
                                        ? "A List Owner can only approve, reject or request changes"
                                        : "Only a List Owner can do that")));
        return http.build();
    }

    private static boolean isOwner(Authentication user) {
        return user != null && user.getAuthorities().stream().anyMatch(authority -> "ROLE_APPROVER".equals(authority.getAuthority()));
    }

    /** What the Approvals screen needs: who am I, the waiting counts and lists, the pending endpoints and the decisions. */
    private static final Pattern OWNER_POSTS = Pattern.compile(
            "/api/(auth/logout|format-templates/\\d+/(approve|reject|request-changes)|subscribers/\\d+/approve-endpoint)");

    static boolean ownerMayCall(HttpServletRequest request) {
        String path = request.getRequestURI();
        if ("GET".equals(request.getMethod())) {
            return path.equals("/api/auth/me") || path.equals("/api/format-templates/waiting") || path.equals("/api/format-templates/counts")
                    || (path.equals("/api/subscribers/page") && "PENDING".equals(request.getParameter("endpointStatus")));
        }
        return "POST".equals(request.getMethod()) && OWNER_POSTS.matcher(path).matches();
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** export.cors.allowed-origins: the frontend origins allowed to call the API with the session cookie (comma separated). */
    @Value("${export.cors.allowed-origins:}")
    private List<String> allowedOrigins;

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins.stream().map(String::trim).filter(o -> !o.isEmpty()).toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private void write(HttpServletResponse response, int status, String message) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
