package gov.ssm.auth.service;

import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.dto.RegistrationForm;
import gov.ssm.auth.repository.AppUserRepository;
import gov.ssm.auth.util.ExcelWorkbookReader;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {
    public static final String DEFAULT_PASSWORD = "Cdac123#$";
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SubmissionAccountLinkService accountLinkService;
    private final Validator validator;

    public RegistrationService(AppUserRepository userRepository, PasswordEncoder passwordEncoder,
            SubmissionAccountLinkService accountLinkService, Validator validator) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.accountLinkService = accountLinkService;
        this.validator = validator;
    }

    @Transactional
    public void register(RegistrationForm form) {
        String email = form.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) throw new EmailAlreadyRegisteredException();
        AppUser user = userRepository.save(new AppUser(email, passwordEncoder.encode(DEFAULT_PASSWORD),
                clean(form.getPaperId()), clean(form.getPatentId()), clean(form.getEmpId()),
                clean(form.getUsername()), clean(form.getTeam())));
        accountLinkService.claimFor(user);
    }

    @Transactional
    public BulkAccountResult importAccounts(byte[] workbookBytes) {
        ExcelWorkbookReader.Workbook workbook = ExcelWorkbookReader.readWorkbook(workbookBytes);
        String emailHeader = workbook.headers().stream()
                .filter(header -> Set.of("useremail", "usermail", "mailid", "email", "emailid", "emailaddress", "mailaddress", "officialemail", "cdacemail", "cdacemailid", "emailidcdac")
                        .contains(normalizeHeader(header)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The header row must include an email column such as 'User Email', 'User Mail', or 'Mail ID'. Download the sample template and add one email per row."));

        Map<String, String> columns = new java.util.HashMap<>();
        for (String header : workbook.headers()) columns.put(normalizeHeader(header), header);
        int created = 0;
        List<SkippedAccount> skipped = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExcelWorkbookReader.Row row : workbook.rows()) {
            String rawEmail = row.values().getOrDefault(emailHeader, "").trim();
            String email = rawEmail.toLowerCase(Locale.ROOT);
            if (email.isBlank()) {
                skipped.add(new SkippedAccount(row.rowNumber(), "User Email is blank."));
                continue;
            }
            RegistrationForm form = new RegistrationForm(email);
            form.setPaperId(value(row, columns, "paperid"));
            form.setPatentId(value(row, columns, "patentid"));
            form.setEmpId(value(row, columns, "empid", "employeeid", "employeeidnumber", "staffid"));
            form.setUsername(value(row, columns, "username", "employeename", "name", "fullname"));
            form.setTeam(value(row, columns, "team", "group", "department", "division"));
            List<String> validationMessages = validator.validate(form).stream()
                    .map(violation -> violation.getMessage()).sorted().toList();
            if (!validationMessages.isEmpty()) {
                skipped.add(new SkippedAccount(row.rowNumber(), String.join(" ", validationMessages)));
                continue;
            }
            if (!seen.add(email)) {
                skipped.add(new SkippedAccount(row.rowNumber(), "This email appears more than once in the workbook."));
                continue;
            }
            try {
                register(form);
                created++;
            } catch (EmailAlreadyRegisteredException exception) {
                skipped.add(new SkippedAccount(row.rowNumber(), "An account with this email already exists."));
            } catch (RuntimeException exception) {
                throw new IllegalStateException("Could not save the account on workbook row " + row.rowNumber()
                        + " (" + email + "). " + safeMessage(exception), exception);
            }
        }
        return new BulkAccountResult(workbook.rows().size(), created, skipped.size(), List.copyOf(skipped));
    }

    private String normalizeHeader(String header) {
        return header == null ? "" : header.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private String value(ExcelWorkbookReader.Row row, Map<String, String> columns, String... aliases) {
        for (String alias : aliases) {
            String header = columns.get(alias);
            if (header != null) return clean(row.values().get(header));
        }
        return null;
    }

    private String clean(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }

    private String safeMessage(Throwable exception) {
        Throwable current = exception;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        String message = current.getMessage();
        if (message == null || message.isBlank()) return "Check the database configuration and account fields.";
        return message.length() > 300 ? message.substring(0, 300) : message;
    }

    public record SkippedAccount(int rowNumber, String reason) {}
    public record BulkAccountResult(int totalRows, int createdCount, int skippedCount, List<SkippedAccount> skippedRows) {}
}
