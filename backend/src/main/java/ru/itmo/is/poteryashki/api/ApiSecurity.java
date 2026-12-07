package ru.itmo.is.poteryashki.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import ru.itmo.is.poteryashki.web.WebSessions;
import ru.itmo.is.poteryashki.web.WebTokens;

import java.util.NoSuchElementException;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication
class ApiSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain apiFilterChain(HttpSecurity http, WebTokens tokens, WebSessions sessions, ObjectMapper json)
            throws Exception {
        var bearer = new BearerTokenAuthenticationEntryPoint();
        AuthenticationEntryPoint unauthorized = (request, response, cause) -> {
            bearer.commence(request, response, cause);
            ApiErrors.write(json, response, HttpStatus.UNAUTHORIZED, "Требуется действующий токен доступа.");
        };
        http.securityMatcher("/api/**")
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // This chain accepts only explicit Authorization headers and never authenticates cookies.
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/api/v1/organizations").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh",
                                "/api/v1/auth/email/confirm", "/api/v1/auth/password/request",
                                "/api/v1/auth/password/reset").permitAll()
                        .requestMatchers("/api/v1/staff/**").hasAnyRole("MODERATOR", "ADMIN")
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler((request, response, cause) ->
                                ApiErrors.write(json, response, HttpStatus.FORBIDDEN, "Недостаточно прав.")))
                .oauth2ResourceServer(resource -> resource.authenticationEntryPoint(unauthorized)
                        .jwt(jwt -> jwt.decoder(tokens::decode)
                        .jwtAuthenticationConverter(token -> {
                            try {
                                return sessions.authentication(token);
                            } catch (SecurityException | NoSuchElementException | IllegalArgumentException failure) {
                                throw new InvalidBearerTokenException("Session expired or revoked", failure);
                            }
                        })));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain docsFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
                                + "script-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'")));
        return http.build();
    }
}
