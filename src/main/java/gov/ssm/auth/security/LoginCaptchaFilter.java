package gov.ssm.auth.security;

import gov.ssm.auth.service.CaptchaService;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

public class LoginCaptchaFilter extends OncePerRequestFilter {

    private final CaptchaService captchaService;

    public LoginCaptchaFilter(CaptchaService captchaService) {
        this.captchaService = captchaService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String requestPath = request.getRequestURI().substring(contextPath.length());
        return !"POST".equalsIgnoreCase(request.getMethod()) || !"/login".equals(requestPath);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!captchaService.isValid(request, request.getParameter("captcha"))) {
            response.sendRedirect(request.getContextPath() + "/login?captchaError");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
