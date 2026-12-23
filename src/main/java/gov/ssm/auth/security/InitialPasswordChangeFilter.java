package gov.ssm.auth.security;

import gov.ssm.auth.repository.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class InitialPasswordChangeFilter extends OncePerRequestFilter {
    private final AppUserRepository users;

    public InitialPasswordChangeFilter(AppUserRepository users) {
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails details) {
            boolean mustChange = users.findByEmailIgnoreCase(details.getUsername())
                    .map(user -> user.isMustChangePassword()).orElse(false);
            String path = request.getServletPath();
            boolean passwordPage = path.equals("/account/initial-password");
            boolean logout = path.equals("/logout");
            boolean asset = path.startsWith("/css/") || path.startsWith("/js/")
                    || path.startsWith("/images/") || path.startsWith("/assets/") || path.equals("/error");
            if (mustChange && !passwordPage && !logout && !asset) {
                response.sendRedirect(request.getContextPath() + "/account/initial-password");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
