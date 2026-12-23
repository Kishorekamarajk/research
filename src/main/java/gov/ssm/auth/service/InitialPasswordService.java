package gov.ssm.auth.service;

import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.repository.AppUserRepository;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InitialPasswordService {
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;

    public InitialPasswordService(AppUserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public boolean changePassword(String email, String password) {
        AppUser user = users.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT)).orElse(null);
        if (user == null || !user.isMustChangePassword()) return false;
        user.changePassword(passwordEncoder.encode(password));
        return true;
    }
}
