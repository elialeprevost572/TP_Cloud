package lum.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/** API sans état : JWT obligatoire sauf sondes, documentation et chemins publics configurés. */
@Configuration
public class LumSecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http,
                                    @Value("${lum.security.public-paths:}") String[] publicPaths) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable) // API sans cookie de session : pas de CSRF
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> {
                a.requestMatchers("/actuator/health/**", "/actuator/prometheus", "/actuator/info",
                        "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                a.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                if (publicPaths.length > 0 && !publicPaths[0].isBlank()) a.requestMatchers(publicPaths).permitAll();
                a.anyRequest().authenticated();
            })
            .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()))
            .addFilterAfter(new WorkspaceFilter(), BearerTokenAuthenticationFilter.class);
        return http.build();
    }
}
