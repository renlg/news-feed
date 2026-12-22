package com.newsfeed.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${app.security.username}")
    private String username;

    @Value("${app.security.password}")
    private String password;

    @Value("${app.security.remember-me-key}")
    private String rememberMeKey;

    /**
     * 固定 BCrypt 哈希(可选)。hash-based remember-me 的签名依赖 UserDetails 的 password,
     * 若每次启动都随机加盐编码, 密码哈希每次都变 → 重启后所有 remember-me cookie 全部失效。
     * 生产在 env.sh 里配 APP_SECURITY_PASSWORD_HASH 固定下来; 不配则退化为仅单次运行内有效。
     */
    @Value("${app.security.password-hash:}")
    private String passwordHash;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**", "/js/**", "/login").permitAll()
                .requestMatchers("/h2-console/**").authenticated()
                .requestMatchers("/astocks/**").authenticated()
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/digest", "/digest/{date}", "/digest/generation-status", "/digest/generation-error", "/search", "/search/api", "/error").permitAll()
                .requestMatchers("/feeds/**", "/api/feeds/**", "/reports/**", "/tags/**", "/digest/**", "/opinion/**", "/api/opinion/**").authenticated()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .defaultSuccessUrl("/feeds", true)
            )
            // 用 hash-based(无状态) remember-me, 不用 DB 持久 token:
            // JdbcTokenRepositoryImpl 每次自动登录都会轮换 token, 浏览器并发请求(多标签/
            // AJAX)带旧 token 会触发 CookieTheftException, Spring 随即删除该用户全部 token
            // → 所有设备被登出, 表现为"记住密码无效"。hash-based 不轮换、无竞态。
            .rememberMe(rememberMe -> rememberMe
                .key(rememberMeKey)
                .userDetailsService(userDetailsService(passwordEncoder()))
                .rememberMeParameter("remember-me")
                .tokenValiditySeconds(30 * 24 * 60 * 60)
                .useSecureCookie(false)
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout=true")
            )
            .csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
            );

        return http.build();
    }

    @Bean
    public UserDetailsService userDetailsService(PasswordEncoder passwordEncoder) {
        // 有配置好的固定哈希就用它(跨重启稳定), 否则按明文现编码
        String encoded = (passwordHash != null && !passwordHash.isBlank())
                ? passwordHash
                : passwordEncoder.encode(password);
        UserDetails user = User.builder()
                .username(username)
                .password(encoded)
                .roles("ADMIN")
                .build();
        return new InMemoryUserDetailsManager(user);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
