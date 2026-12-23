package gov.ssm.auth.security;

import java.util.Locale;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;

public class AdminAuthenticationProvider implements AuthenticationProvider {
    private final String adminEmail;
    private final String adminPasswordHash;
    private final PasswordEncoder passwordEncoder;

    public AdminAuthenticationProvider(PasswordEncoder passwordEncoder, String adminEmail, String adminPassword) {
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        this.adminPasswordHash = adminPassword.isBlank() ? "" : passwordEncoder.encode(adminPassword);
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String suppliedEmail = authentication.getName().trim();
        if (!suppliedEmail.equalsIgnoreCase(adminEmail)) return null;
        Object credential = authentication.getCredentials();
        if (adminPasswordHash.isBlank() || credential == null
                || !passwordEncoder.matches(credential.toString(), adminPasswordHash)) {
            throw new BadCredentialsException("Invalid administrator credentials.");
        }
        User principal = new User(adminEmail, adminPasswordHash, java.util.List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
