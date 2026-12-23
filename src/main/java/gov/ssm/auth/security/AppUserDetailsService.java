package gov.ssm.auth.security;

import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.repository.AppUserRepository;
import gov.ssm.auth.service.SubmissionAccountLinkService;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository userRepository;
    private final SubmissionAccountLinkService accountLinkService;

    public AppUserDetailsService(AppUserRepository userRepository, SubmissionAccountLinkService accountLinkService) {
        this.userRepository = userRepository;
        this.accountLinkService = accountLinkService;
    }

    @Override
    public UserDetails loadUserByUsername(String identifier) throws UsernameNotFoundException {
        String email = identifier.trim();
        if (!email.toLowerCase(java.util.Locale.ROOT).endsWith("@cdac.in")) {
            throw new UsernameNotFoundException("Use your C-DAC email address.");
        }
        AppUser user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found."));
        accountLinkService.claimFor(user);
        return User.withUsername(user.getEmail())
                .password(user.getPassword())
                .roles("USER")
                .build();
    }
}
