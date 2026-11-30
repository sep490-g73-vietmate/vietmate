package com.vietmate.common.config;

import com.vietmate.common.security.CustomAuthenticationFailureHandler;
import com.vietmate.common.security.CustomAuthenticationSuccessHandler;
import com.vietmate.common.security.CustomUserDetailsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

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
        http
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
            );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
