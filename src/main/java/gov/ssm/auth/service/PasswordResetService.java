package gov.ssm.auth.service;

import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.repository.AppUserRepository;
import jakarta.servlet.http.HttpSession;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {
    private static final String OTP_KEY = "passwordResetOtp";
    private static final String EMAIL_KEY = "passwordResetEmail";
    private static final String EXPIRES_KEY = "passwordResetExpires";
    private static final String ATTEMPTS_KEY = "passwordResetAttempts";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenders;

    public PasswordResetService(AppUserRepository users, PasswordEncoder passwordEncoder, ObjectProvider<JavaMailSender> mailSenders) {
        this.users = users; this.passwordEncoder = passwordEncoder; this.mailSenders = mailSenders;
    }

    public void requestCode(String email, HttpSession session) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("^[a-z0-9._%+-]+@cdac\\.in$")) return;
        AppUser user = users.findByEmailIgnoreCase(normalized).orElse(null);
        if (user == null) return;
        sendCode(user, session);
    }

    public boolean resendCode(HttpSession session) {
        Object savedEmail = session.getAttribute(EMAIL_KEY);
        if (!(savedEmail instanceof String email) || email.isBlank()) return false;
        AppUser user = users.findByEmailIgnoreCase(email).orElse(null);
        if (user == null) return false;
        sendCode(user, session);
        return true;
    }

    private void sendCode(AppUser user, HttpSession session) {
        JavaMailSender sender = mailSenders.getIfAvailable();
        if (sender == null) throw new IllegalStateException("Password reset email is not configured. Set MAIL_HOST, MAIL_USERNAME, and MAIL_PASSWORD.");
        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(user.getEmail());
        message.setSubject("C-DAC account password reset");
        message.setText("Your password reset code is " + otp + ". It expires in 5 minutes.");
        sender.send(message);
        session.setAttribute(OTP_KEY, passwordEncoder.encode(otp));
        session.setAttribute(EMAIL_KEY, user.getEmail());
        session.setAttribute(EXPIRES_KEY, Instant.now().plusSeconds(300).toEpochMilli());
        session.setAttribute(ATTEMPTS_KEY, 0);
        session.removeAttribute("passwordResetVerified");
    }

    public boolean verifyCode(String otp, HttpSession session) {
        Object saved = session.getAttribute(OTP_KEY);
        Object expires = session.getAttribute(EXPIRES_KEY);
        Object attempts = session.getAttribute(ATTEMPTS_KEY);
        if (!(saved instanceof String hash) || !(expires instanceof Long expiry) || Instant.now().toEpochMilli() > expiry
                || (attempts instanceof Integer count && count >= 5)) return false;
        int count = attempts instanceof Integer value ? value : 0;
        session.setAttribute(ATTEMPTS_KEY, count + 1);
        boolean valid = otp != null && otp.matches("[0-9]{6}") && passwordEncoder.matches(otp, hash);
        if (valid) session.setAttribute("passwordResetVerified", true);
        return valid;
    }

    @Transactional
    public boolean updatePassword(String password, HttpSession session) {
        if (!Boolean.TRUE.equals(session.getAttribute("passwordResetVerified"))) return false;
        Object email = session.getAttribute(EMAIL_KEY);
        if (!(email instanceof String address)) return false;
        AppUser user = users.findByEmailIgnoreCase(address).orElse(null);
        if (user == null) return false;
        user.changePassword(passwordEncoder.encode(password));
        session.removeAttribute(OTP_KEY); session.removeAttribute(EMAIL_KEY); session.removeAttribute(EXPIRES_KEY);
        session.removeAttribute(ATTEMPTS_KEY); session.removeAttribute("passwordResetVerified");
        return true;
    }
}
