package gov.ssm.auth.security;

import gov.ssm.auth.service.CaptchaService;
import gov.ssm.auth.repository.AppUserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.beans.factory.annotation.Value;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.AuthenticationEntryPoint;

@Configuration
public class SecurityConfiguration {
    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    private SecurityContextRepository securityContextRepository(String sessionAttribute) {
        HttpSessionSecurityContextRepository repository = new HttpSessionSecurityContextRepository();
        repository.setSpringSecurityContextKey(sessionAttribute);
        return repository;
    }

    @Bean
    @Order(1)
    public SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, PasswordEncoder passwordEncoder,
            @Value("${app.admin.email:admin@cdac.in}") String adminEmail,
            @Value("${app.admin.password:}") String adminPassword) throws Exception {
        RequestMatcher adminRoutes = request -> {
            String path = request.getServletPath();
            return path.equals("/adminportal") || path.startsWith("/adminportal/") || path.startsWith("/admin/");
        };
        HttpSessionCsrfTokenRepository adminCsrf = new HttpSessionCsrfTokenRepository();
        adminCsrf.setSessionAttributeName("SPRING_SECURITY_ADMIN_CSRF_TOKEN");
        SecurityContextRepository adminContext = securityContextRepository("SPRING_SECURITY_ADMIN_CONTEXT");
        http.securityMatcher(adminRoutes)
                .csrf(csrf -> csrf.csrfTokenRepository(adminCsrf))
                .securityContext(context -> context.securityContextRepository(adminContext))
                .authenticationManager(new ProviderManager(new AdminAuthenticationProvider(passwordEncoder, adminEmail, adminPassword)))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/adminportal", "/adminportal/authenticate", "/css/**", "/js/**", "/images/**", "/assets/**", "/error").permitAll()
                        // Admin sessions created before the role prefix was standardized may carry ADMIN.
                        // Keep KPI data private to admin authorities while accepting either stored form.
                        .requestMatchers("/admin/api/**").hasAnyAuthority("ROLE_ADMIN", "ADMIN")
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/adminportal")
                        .loginProcessingUrl("/adminportal/authenticate")
                        .defaultSuccessUrl("/admin/dashboard", true)
                        .failureUrl("/adminportal?error")
                        .permitAll())
                .exceptionHandling(exception -> exception
                        .defaultAuthenticationEntryPointFor(
                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                request -> request.getServletPath().startsWith("/admin/api/"))
                        .accessDeniedHandler((request, response, denied) -> {
                            if (request.getServletPath().startsWith("/admin/api/")) {
                                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                                return;
                            }
                            String path = request.getServletPath();
                            if ("POST".equalsIgnoreCase(request.getMethod()) && "/admin/logout".equals(path)) {
                                jakarta.servlet.http.HttpSession session = request.getSession(false);
                                if (session != null) {
                                    session.removeAttribute("SPRING_SECURITY_ADMIN_CONTEXT");
                                    session.removeAttribute("SPRING_SECURITY_ADMIN_CSRF_TOKEN");
                                }
                                response.sendRedirect(request.getContextPath() + "/adminportal?logout");
                            } else if ("POST".equalsIgnoreCase(request.getMethod()) && "/adminportal/authenticate".equals(path)) {
                                response.sendRedirect(request.getContextPath() + "/adminportal?csrfError");
                            } else if ("POST".equalsIgnoreCase(request.getMethod()) && path.startsWith("/admin/papers/fields")) {
                                response.sendRedirect(request.getContextPath() + "/admin/papers?csrfError");
                            } else if ("POST".equalsIgnoreCase(request.getMethod()) && path.startsWith("/admin/patents/fields")) {
                                response.sendRedirect(request.getContextPath() + "/admin/patents?csrfError");
                            } else if ("GET".equalsIgnoreCase(request.getMethod()) && path.startsWith("/admin/")) {
                                response.sendRedirect(request.getContextPath() + "/adminportal?unauthorized");
                            } else {
                                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                            }
                        }))
                .logout(logout -> logout.logoutUrl("/admin/logout").logoutSuccessUrl("/adminportal?logout")
                        .invalidateHttpSession(true).clearAuthentication(true).deleteCookies("JSESSIONID"))
                .sessionManagement(session -> session.sessionFixation(fixation -> fixation.migrateSession()));
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain userSecurityFilterChain(HttpSecurity http, CaptchaService captchaService,
            AppUserRepository users) throws Exception {
        HttpSessionCsrfTokenRepository userCsrf = new HttpSessionCsrfTokenRepository();
        userCsrf.setSessionAttributeName("SPRING_SECURITY_USER_CSRF_TOKEN");
        SecurityContextRepository userContext = securityContextRepository("SPRING_SECURITY_USER_CONTEXT");
        http.authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/", "/login", "/captcha/refresh", "/register", "/forgot-password", "/reset-password", "/reset-password/**", "/error", "/css/**", "/js/**", "/images/**", "/assets/**").permitAll()
                        .requestMatchers("/home", "/workspace", "/submissions/**", "/api/author-suggestions").hasRole("USER")
                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.csrfTokenRepository(userCsrf))
                .securityContext(context -> context.securityContextRepository(userContext))
                .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/home", true).permitAll())
                .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true).clearAuthentication(true).deleteCookies("JSESSIONID"))
                .exceptionHandling(exception -> exception
                        .defaultAuthenticationEntryPointFor((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            response.getWriter().write("[]");
                        }, request -> request.getServletPath().equals("/api/author-suggestions"))
                        .accessDeniedHandler((request, response, denied) -> {
                    if ("POST".equalsIgnoreCase(request.getMethod()) && "/logout".equals(request.getServletPath())) {
                        jakarta.servlet.http.HttpSession session = request.getSession(false);
                        if (session != null) {
                            session.removeAttribute("SPRING_SECURITY_USER_CONTEXT");
                            session.removeAttribute("SPRING_SECURITY_USER_CSRF_TOKEN");
                        }
                        response.sendRedirect(request.getContextPath() + "/login?logout");
                    } else if ("POST".equalsIgnoreCase(request.getMethod()) && "/login".equals(request.getServletPath())) {
                        response.sendRedirect(request.getContextPath() + "/login?csrfError");
                    } else if (request.getServletPath().equals("/api/author-suggestions")) {
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        response.setContentType("application/json");
                        response.getWriter().write("[]");
                    } else {
                        response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    }
                }))
                .sessionManagement(session -> session.sessionFixation(fixation -> fixation.migrateSession()))
                // Let Spring Security validate CSRF first. Otherwise a stale CSRF
                // token is misreported as an invalid CAPTCHA and consumes the
                // session's one-time CAPTCHA challenge.
                .addFilterAfter(new LoginCaptchaFilter(captchaService), CsrfFilter.class)
                .addFilterAfter(new InitialPasswordChangeFilter(users), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
