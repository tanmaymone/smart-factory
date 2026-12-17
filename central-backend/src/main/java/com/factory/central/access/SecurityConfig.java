package com.factory.central.access;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final AuthProperties authProperties;
    private final AuthSessionRepository sessionRepository;
    private final ActorRepository actorRepository;
    private final EdgeSiteCredentialRepository credentialRepository;
    private final ActorUserDetailsService userDetailsService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    public SecurityConfig(
            AuthProperties authProperties,
            AuthSessionRepository sessionRepository,
            ActorRepository actorRepository,
            EdgeSiteCredentialRepository credentialRepository,
            ActorUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder,
            Clock clock,
            ObjectMapper objectMapper) {
        this.authProperties = authProperties;
        this.sessionRepository = sessionRepository;
        this.actorRepository = actorRepository;
        this.credentialRepository = credentialRepository;
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.objectMapper = objectMapper;
    }

    @Bean
    CookieCsrfTokenRepository cookieCsrfTokenRepository() {
        CookieCsrfTokenRepository repo = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repo.setCookiePath("/");
        repo.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repo;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, CookieCsrfTokenRepository cookieCsrfTokenRepository) throws Exception {
        SessionCookieAuthenticationFilter sessionFilter =
                new SessionCookieAuthenticationFilter(
                        authProperties, sessionRepository, actorRepository, clock);
        EdgeTokenAuthenticationFilter edgeFilter = new EdgeTokenAuthenticationFilter(credentialRepository);
        CsrfTokenRequestAttributeHandler requestHandler = new CsrfTokenRequestAttributeHandler();
        http.csrf(csrf -> csrf.csrfTokenRepository(cookieCsrfTokenRepository)
                .csrfTokenRequestHandler(requestHandler)
                .requireCsrfProtectionMatcher(new LogbookReadingsCsrfMatcher(authProperties)));
        http.exceptionHandling(ex -> ex.accessDeniedHandler(logbookCsrfAccessDeniedHandler()));
        http.httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.cacheControl(cache -> {}))
                // RBAC enforced by AccessInterceptor; OPEN /api/auth biometric routes rely on permitAll here.
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .addFilterBefore(edgeFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(sessionFilter, EdgeTokenAuthenticationFilter.class);
        return http.build();
    }

  @Bean
  AuthenticationManager authenticationManager() {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
    provider.setUserDetailsService(userDetailsService);
    provider.setPasswordEncoder(passwordEncoder);
    provider.setHideUserNotFoundExceptions(true);
    return new ProviderManager(provider);
  }

    private AccessDeniedHandler logbookCsrfAccessDeniedHandler() {
        return (HttpServletRequest request, HttpServletResponse response, org.springframework.security.access.AccessDeniedException ex)
                -> {
            if (!(ex instanceof CsrfException)) {
                response.sendError(HttpStatus.FORBIDDEN.value());
                return;
            }
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(
                    response.getOutputStream(),
                    AccessErrorResponse.of(AccessErrorCode.CSRF_TOKEN_INVALID, "Missing or invalid CSRF token"));
        };
    }
}