package gov.ssm.auth.service;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import javax.imageio.ImageIO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;

@Service
public class CaptchaService {

    static final String CODE_ATTRIBUTE = CaptchaService.class.getName() + ".code";
    static final String CREATED_AT_ATTRIBUTE = CaptchaService.class.getName() + ".createdAt";

    private static final String CHARACTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
    private static final String UPPERCASE = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWERCASE = "abcdefghjkmnpqrstuvwxyz";
    private static final Duration VALIDITY = Duration.ofMinutes(5);

    private final SecureRandom random = new SecureRandom();

    public String createCaptchaImage(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        Object existingCode = session.getAttribute(CODE_ATTRIBUTE);
        Object existingCreatedAt = session.getAttribute(CREATED_AT_ATTRIBUTE);
        String code;
        if (existingCode instanceof String currentCode
                && existingCreatedAt instanceof Instant createdAt
                && Instant.now().isBefore(createdAt.plus(VALIDITY))) {
            code = currentCode;
        } else {
            code = createCode();
            session.setAttribute(CODE_ATTRIBUTE, code);
            session.setAttribute(CREATED_AT_ATTRIBUTE, Instant.now());
        }

        return renderCaptchaImage(code);
    }

    public String refreshCaptchaImage(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        session.removeAttribute(CODE_ATTRIBUTE);
        session.removeAttribute(CREATED_AT_ATTRIBUTE);
        return createCaptchaImage(request);
    }

    private String renderCaptchaImage(String code) {

        BufferedImage image = new BufferedImage(190, 60, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());

            for (int i = 0; i < 9; i++) {
                graphics.setColor(new Color(175, 190, 210));
                graphics.drawLine(random.nextInt(190), random.nextInt(60),
                        random.nextInt(190), random.nextInt(60));
            }

            for (int i = 0; i < code.length(); i++) {
                char character = code.charAt(i);
                boolean lowercase = Character.isLowerCase(character);
                graphics.setFont(new Font(lowercase ? Font.SERIF : Font.SANS_SERIF,
                        lowercase ? Font.ITALIC : Font.BOLD,
                        lowercase ? 24 : 32));
                graphics.setColor(lowercase
                        ? new Color(0, 92, 175)
                        : new Color(20, 40, 75));
                graphics.drawString(String.valueOf(character), 18 + i * 27, 42 + random.nextInt(9));
            }
        } finally {
            graphics.dispose();
        }

        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", output)) {
                throw new IllegalStateException("PNG image writer is unavailable.");
            }
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not encode the login CAPTCHA image.", exception);
        }
    }

    public boolean isValid(HttpServletRequest request, String answer) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }

        Object expectedValue = session.getAttribute(CODE_ATTRIBUTE);
        Object createdAtValue = session.getAttribute(CREATED_AT_ATTRIBUTE);
        session.removeAttribute(CODE_ATTRIBUTE);
        session.removeAttribute(CREATED_AT_ATTRIBUTE);

        if (!(expectedValue instanceof String expected)
                || !(createdAtValue instanceof Instant createdAt)
                || answer == null
                || answer.strip().length() != 6
                || Instant.now().isAfter(createdAt.plus(VALIDITY))) {
            return false;
        }

        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        byte[] answerBytes = answer.strip().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, answerBytes);
    }

    private String createCode() {
        StringBuilder code = new StringBuilder(6);
        code.append(UPPERCASE.charAt(random.nextInt(UPPERCASE.length())));
        code.append(LOWERCASE.charAt(random.nextInt(LOWERCASE.length())));
        for (int i = 2; i < 6; i++) {
            code.append(CHARACTERS.charAt(random.nextInt(CHARACTERS.length())));
        }
        for (int i = code.length() - 1; i > 0; i--) {
            int swapIndex = random.nextInt(i + 1);
            char current = code.charAt(i);
            code.setCharAt(i, code.charAt(swapIndex));
            code.setCharAt(swapIndex, current);
        }
        return code.toString();
    }
}
