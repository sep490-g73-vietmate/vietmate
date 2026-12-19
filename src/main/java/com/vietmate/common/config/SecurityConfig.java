package com.vietmate.common.config;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.security.CustomAuthenticationFailureHandler;
import com.vietmate.common.security.CustomAuthenticationSuccessHandler;
import com.vietmate.common.security.CustomUserDetailsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.time.LocalDateTime;

/**
 * Sign-in, sign-out and URL permissions (FE-01, SDD III.1). Admin pages need ROLE_ADMIN here and the admin
 * services check the role again with @PreAuthorize, so hiding a button is never the only protection.
 * Sessions end after 30 minutes without activity (server.servlet.session.timeout); the remember-me cookie is
 * signed with REMEMBER_ME_KEY from .env.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;
    private final CustomAuthenticationSuccessHandler successHandler;
    private final CustomAuthenticationFailureHandler failureHandler;
    private final String rememberMeKey;
    private UserRepository userRepository;

    @Autowired(required = false)
    public void setUserRepository(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public SecurityConfig(CustomUserDetailsService userDetailsService,
                          CustomAuthenticationSuccessHandler successHandler,
                          CustomAuthenticationFailureHandler failureHandler,
                          @Value("${vietmate.security.remember-me-key:dev-only-remember-me-key}") String rememberMeKey) {
        this.userDetailsService = userDetailsService;
        this.successHandler = successHandler;
        this.failureHandler = failureHandler;
        this.rememberMeKey = (rememberMeKey == null || rememberMeKey.isBlank())
                ? "dev-only-remember-me-key"
                : rememberMeKey;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // DEF-85: only save real user page GET requests; never save background /ws, /api, XHR or asset calls
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        requestCache.setRequestMatcher(userPageRequestMatcher());

        http
            .requestCache(cache -> cache.requestCache(requestCache))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/css/**",
                    "/images/**",
                    "/img/**",
                    "/js/**",
                    "/uploads/**",
                    "/favicon.ico",
                    "/error"
                ).permitAll()
                .requestMatchers(
                    "/",
                    "/sign-in",
                    "/register",
                    "/verify-email",
                    "/resend-verification",
                    "/forgot-password",
                    "/reset-password",
                    "/reset-password/**"
                ).permitAll()
                // Guests browse public trips and recommended trips (UC006 – UC009); joining, favourites,
                // comparison and reports still need an account.
                .requestMatchers(HttpMethod.GET,
                    "/discover",
                    "/discover/{tripId:\\d+}",
                    "/trips/explore",
                    "/recommended-trips",
                    "/recommended-trips/**",
                    "/shared-itineraries/*",
                    // Banner click links and images of approved banners are public (BR-30, BR-31)
                    "/ads/click/*",
                    "/ads/banners/*/image",
                    // Destination cover photos on public trip cards (UI round 4)
                    "/destination-photos",
                    // Terms of Use and Partner Terms, linked from the consent boxes (UC001, UC133)
                    "/terms",
                    "/partner-terms"
                ).permitAll()
                // Health check for monitoring / deployment (status only, no details)
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers("/actuator/**").hasRole("ADMIN")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                // Developer pages (screen index, AI place-search tests) are not for guests or travellers
                .requestMatchers("/dev/**").hasRole("ADMIN")
                .requestMatchers("/profile", "/profile/**", "/dashboard", "/dashboard/**").authenticated()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/sign-in")
                .loginProcessingUrl("/sign-in")
                .usernameParameter("username")
                .passwordParameter("password")
                .successHandler(successHandler)
                .failureHandler(failureHandler)
                .permitAll()
            )
            .rememberMe(remember -> remember
                .key(rememberMeKey)
                .tokenValiditySeconds(86400 * 14) // 14 ngày
                .rememberMeParameter("remember-me")
                .userDetailsService(userDetailsService)
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/sign-in?logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID", "remember-me")
                .permitAll()
            )
            // DEF-71: Expired session on POST (CSRF missing/invalid) redirects cleanly to sign-in instead of 403
            .exceptionHandling(ex -> ex
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    if (accessDeniedException instanceof CsrfException) {
                        boolean hasExpiredSession = request.getRequestedSessionId() != null
                                && !request.isRequestedSessionIdValid();
                        boolean protectedPostUnauthenticated = request.getUserPrincipal() == null
                                && !isPublicAuthPost(request);
                        if (hasExpiredSession || protectedPostUnauthenticated) {
                            response.sendRedirect(request.getContextPath() + "/sign-in?expired=true");
                            return;
                        }
                    }
                    response.sendError(403, "Forbidden");
                })
            );

        return http.build();
    }

    private boolean isPublicAuthPost(jakarta.servlet.http.HttpServletRequest request) {
        String path = request.getRequestURI();
        String ctx = request.getContextPath();
        if (ctx != null && !ctx.isEmpty() && path.startsWith(ctx)) {
            path = path.substring(ctx.length());
        }
        return path.equals("/sign-in")
                || path.equals("/register")
                || path.equals("/forgot-password")
                || path.equals("/reset-password")
                || path.equals("/resend-verification");
    }

    /**
     * DEF-73: Verify password FIRST, then check account lock/verification status in post-authentication checks
     * so wrong passwords never reveal whether an account is locked, unverified, or does not exist.
     */
    @Bean
    public DaoAuthenticationProvider authenticationProvider(PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        provider.setHideUserNotFoundExceptions(true);
        provider.setPostAuthenticationChecks(userDetailsService::verifyPostAuthenticationStatus);
        return provider;
    }

    private RequestMatcher userPageRequestMatcher() {
        return request -> {
            if (!"GET".equalsIgnoreCase(request.getMethod())) {
                return false;
            }
            if ("XMLHttpRequest".equalsIgnoreCase(request.getHeader("X-Requested-With"))) {
                return false;
            }
            String secFetchDest = request.getHeader("Sec-Fetch-Dest");
            if (secFetchDest != null && !"document".equalsIgnoreCase(secFetchDest)) {
                return false;
            }
            String accept = request.getHeader("Accept");
            if (accept != null && !accept.contains("text/html") && !accept.contains("*/*")) {
                return false;
            }
            String path = request.getRequestURI();
            String ctx = request.getContextPath();
            if (ctx != null && !ctx.isEmpty() && path.startsWith(ctx)) {
                path = path.substring(ctx.length());
            }
            return !(path.startsWith("/ws")
                    || path.startsWith("/api/")
                    || path.startsWith("/notifications/api/")
                    || path.startsWith("/ads/")
                    || path.startsWith("/map-tiles/")
                    || path.startsWith("/actuator/")
                    || path.startsWith("/error")
                    || path.equals("/favicon.ico"));
        };
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
