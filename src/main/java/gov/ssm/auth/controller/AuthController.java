package gov.ssm.auth.controller;

import gov.ssm.auth.service.CaptchaService;
import gov.ssm.auth.service.ResearchSubmissionService;
import gov.ssm.auth.service.PasswordResetService;
import gov.ssm.auth.service.PaperFormFieldService;
import gov.ssm.auth.service.PatentFormFieldService;
import gov.ssm.auth.service.InitialPasswordService;
import gov.ssm.auth.dao.PaperFormField;
import gov.ssm.auth.dao.PatentFormField;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.util.MultiValueMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.mail.MailException;
import java.util.LinkedHashMap;
import java.util.List;

@Controller
public class AuthController {

    private final CaptchaService captchaService;
    private final ResearchSubmissionService researchSubmissionService;
    private final PasswordResetService passwordResetService;
    private final PaperFormFieldService paperFormFieldService;
    private final PatentFormFieldService patentFormFieldService;
    private final InitialPasswordService initialPasswordService;

    public AuthController(CaptchaService captchaService, ResearchSubmissionService researchSubmissionService, PasswordResetService passwordResetService, PaperFormFieldService paperFormFieldService, PatentFormFieldService patentFormFieldService, InitialPasswordService initialPasswordService) {
        this.captchaService = captchaService;
        this.researchSubmissionService = researchSubmissionService;
        this.passwordResetService = passwordResetService;
        this.paperFormFieldService = paperFormFieldService;
        this.patentFormFieldService = patentFormFieldService;
        this.initialPasswordService = initialPasswordService;
    }

    @GetMapping("/account/initial-password")
    public String initialPasswordPage() { return "initial-password"; }

    @PostMapping("/account/initial-password")
    public String updateInitialPassword(@AuthenticationPrincipal UserDetails user,
            @RequestParam String password, @RequestParam String confirmPassword,
            RedirectAttributes redirectAttributes) {
        if (user == null) return "redirect:/login";
        if (!password.equals(confirmPassword) || password.length() < 12
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            redirectAttributes.addFlashAttribute("initialPasswordError", "Use a password between 12 and 72 characters, and make both entries match.");
            return "redirect:/account/initial-password";
        }
        if (!initialPasswordService.changePassword(user.getUsername(), password)) return "redirect:/home";
        return "redirect:/home?passwordChanged";
    }

    @GetMapping({"/login", "/"})
    public String login(HttpServletRequest request, HttpServletResponse response, Model model) {
        response.setHeader("Cache-Control", "no-store");
        // Eagerly materialize the CSRF token in HttpSession before Thymeleaf renders
        // so the JSESSIONID cookie and token are always committed together.
        Object csrf = request.getAttribute(org.springframework.security.web.csrf.CsrfToken.class.getName());
        if (csrf instanceof org.springframework.security.web.csrf.CsrfToken csrfToken) {
            csrfToken.getToken();
        }
        // Keep the challenge stable across reloads; the explicit refresh link
        // replaces it when the user asks for a new one.
        model.addAttribute("captchaImage", captchaService.createCaptchaImage(request));
        return "login";
    }

    @GetMapping(value = "/captcha/refresh", produces = "text/plain")
    @ResponseBody
    public String refreshCaptcha(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        return captchaService.refreshCaptchaImage(request);
    }

    @GetMapping("/register")
    public String register() { return "redirect:/login?accountManaged"; }

    @PostMapping("/register")
    public String rejectPublicRegistration() { return "redirect:/login?accountManaged"; }

    @GetMapping("/home")
    public String home(@AuthenticationPrincipal UserDetails user, Model model) {
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("email", user.getUsername());
        model.addAttribute("submissions", researchSubmissionService.findForDashboard(user.getUsername()));
        return "user-dashboard";
    }

    @GetMapping("/workspace")
    public String workspace(@AuthenticationPrincipal UserDetails user, Model model,
            @RequestParam(defaultValue = "PAPER") String type,
            @RequestParam(required = false) Long editPaper,
            @RequestParam(required = false) Long editPatent) {
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("email", user.getUsername());
        model.addAttribute("selectedTopic", "PAPER".equalsIgnoreCase(type) ? "paper" : "patent");
        model.addAttribute("submissions", researchSubmissionService.findForUser(user.getUsername()));
        model.addAttribute("paperFormFields", paperFormFieldService.activeFields());
        model.addAttribute("paperAllFields", paperFormFieldService.allFields());
        model.addAttribute("researchDomains", gov.ssm.auth.service.ResearchDomains.options());
        model.addAttribute("patentFormFields", patentFormFieldService.activeFields());
        model.addAttribute("patentAllFields", patentFormFieldService.allFields());
        if (editPaper != null) {
            try {
                var paper = researchSubmissionService.findEditablePaper(user.getUsername(), editPaper);
                model.addAttribute("editPaperId", paper.getId());
                model.addAttribute("editPaperFields", paper.getDetailsJson());
                model.addAttribute("editPaperValues", researchSubmissionService.editablePaperFields(user.getUsername(), editPaper));
            } catch (IllegalArgumentException exception) {
                model.addAttribute("submissionError", exception.getMessage());
            }
        }
        if (editPatent != null) {
            try {
                var patent = researchSubmissionService.findEditablePatent(user.getUsername(), editPatent);
                model.addAttribute("editPatentId", patent.getId());
                model.addAttribute("editPatentFields", patent.getDetailsJson());
            } catch (IllegalArgumentException exception) {
                model.addAttribute("submissionError", exception.getMessage());
            }
        }
        return "home";
    }

    @GetMapping("/api/paper-title-suggestions")
    @ResponseBody
    public java.util.List<gov.ssm.auth.dto.PaperTitleSuggestion> paperTitleSuggestions(@AuthenticationPrincipal UserDetails user,
            @RequestParam(defaultValue = "") String q) {
        if (user == null) return java.util.List.of();
        return researchSubmissionService.suggestPaperTitles(user.getUsername(), q);
    }

    @GetMapping("/api/patent-title-suggestions")
    @ResponseBody
    public java.util.List<gov.ssm.auth.dto.PatentTitleSuggestion> patentTitleSuggestions(@AuthenticationPrincipal UserDetails user,
            @RequestParam(defaultValue = "") String q) {
        if (user == null) return java.util.List.of();
        return researchSubmissionService.suggestPatentTitles(user.getUsername(), q);
    }

    @GetMapping("/api/author-suggestions")
    @ResponseBody
    public java.util.List<gov.ssm.auth.dto.AuthorSuggestion> authorSuggestions(@AuthenticationPrincipal UserDetails user,
            @RequestParam(defaultValue = "") String q) {
        if (user == null) return java.util.List.of();
        return researchSubmissionService.suggestAuthors(user.getUsername(), q);
    }

    @GetMapping("/submissions")
    public String submissions(@AuthenticationPrincipal UserDetails user, Model model) {
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("email", user.getUsername());
        model.addAttribute("submissions", researchSubmissionService.findForUser(user.getUsername()));
        return "submissions";
    }

    @GetMapping("/submissions/report")
    public String submissionReport(@AuthenticationPrincipal UserDetails user, Model model) {
        if (user == null) return "redirect:/login";
        List<Object> submissions = researchSubmissionService.findForUser(user.getUsername());
        model.addAttribute("email", user.getUsername());
        model.addAttribute("submissions", submissions);
        model.addAttribute("paperCount", submissions.stream().filter(item -> item instanceof gov.ssm.auth.dao.PaperInformation).count());
        model.addAttribute("patentCount", submissions.stream().filter(item -> item instanceof gov.ssm.auth.dao.PatentInformation).count());
        return "submission-report";
    }

    @GetMapping("/submissions/paper/{id}/edit")
    public String editPaper(@AuthenticationPrincipal UserDetails user, @PathVariable Long id,
            RedirectAttributes redirectAttributes) {
        if (user == null) return "redirect:/login";
        try {
            researchSubmissionService.findEditablePaper(user.getUsername(), id);
            return "redirect:/workspace?type=PAPER&editPaper=" + id;
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("submissionError", exception.getMessage());
            return "redirect:/submissions";
        }
    }

    @GetMapping("/submissions/patent/{id}/edit")
    public String editPatent(@AuthenticationPrincipal UserDetails user, @PathVariable Long id,
            RedirectAttributes redirectAttributes) {
        if (user == null) return "redirect:/login";
        try {
            researchSubmissionService.findEditablePatent(user.getUsername(), id);
            return "redirect:/workspace?type=PATENT&editPatent=" + id;
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("submissionError", exception.getMessage());
            return "redirect:/submissions";
        }
    }

    @PostMapping("/submissions/{type}/{id}/delete")
    public String deleteSubmission(@AuthenticationPrincipal UserDetails user,
            @PathVariable String type, @PathVariable Long id,
            RedirectAttributes redirectAttributes) {
        boolean deleted = researchSubmissionService.deleteForUser(user.getUsername(), type, id);
        if (deleted) {
            redirectAttributes.addFlashAttribute("submissionSuccess", "Your " + type.toLowerCase(java.util.Locale.ROOT) + " record was deleted.");
        } else {
            redirectAttributes.addFlashAttribute("submissionError", "That record was not found in your account.");
        }
        return "redirect:/submissions";
    }

    @GetMapping("/submissions/{type}/{id}/pdf")
    public org.springframework.http.ResponseEntity<byte[]> downloadSubmissionPdf(
            @AuthenticationPrincipal UserDetails user, @PathVariable String type, @PathVariable Long id) {
        if (user == null) return org.springframework.http.ResponseEntity.status(401).build();
        String normalizedType = type == null ? "" : type.trim().toUpperCase(java.util.Locale.ROOT);
        Object record = researchSubmissionService.findForUser(user.getUsername()).stream()
                .filter(item -> item instanceof gov.ssm.auth.dao.PaperInformation || item instanceof gov.ssm.auth.dao.PatentInformation)
                .filter(item -> java.util.Objects.equals(item instanceof gov.ssm.auth.dao.PaperInformation paper ? paper.getId()
                        : ((gov.ssm.auth.dao.PatentInformation) item).getId(), id))
                .filter(item -> normalizedType.equals(item instanceof gov.ssm.auth.dao.PaperInformation ? "PAPER" : "PATENT"))
                .findFirst().orElse(null);
        if (record == null) return org.springframework.http.ResponseEntity.notFound().build();

        String title;
        String submittedBy;
        java.time.Instant createdAt;
        String details;
        if (record instanceof gov.ssm.auth.dao.PaperInformation paper) {
            title = paper.getTitle(); submittedBy = paper.getSubmittedByName(); createdAt = paper.getCreatedAt(); details = paper.getDetailsJson();
        } else {
            gov.ssm.auth.dao.PatentInformation patent = (gov.ssm.auth.dao.PatentInformation) record;
            title = patent.getTitle(); submittedBy = patent.getSubmittedByName(); createdAt = patent.getCreatedAt(); details = patent.getDetailsJson();
        }
        java.util.Map<String, String> fields = new java.util.LinkedHashMap<>();
        try {
            com.fasterxml.jackson.databind.JsonNode node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(details);
            node.fields().forEachRemaining(entry -> {
                if (entry.getValue().isValueNode() && !entry.getKey().equalsIgnoreCase("title"))
                    fields.put(entry.getKey(), entry.getValue().asText(""));
            });
        } catch (Exception ignored) { }
        String date = java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.ENGLISH)
                .withZone(java.time.ZoneId.systemDefault()).format(createdAt);
        byte[] pdf = gov.ssm.auth.util.SubmissionPdfGenerator.generate(title, normalizedType, submittedBy, date, fields);
        String safeTitle = title == null ? "submission" : title.replaceAll("[^A-Za-z0-9._-]+", "_");
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + normalizedType.toLowerCase(java.util.Locale.ROOT) + "_" + safeTitle + ".pdf\"")
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/submissions")
    public String createSubmission(@AuthenticationPrincipal UserDetails user,
            @RequestParam MultiValueMap<String, String> params,
            RedirectAttributes redirectAttributes) {
        String type = params.getFirst("type");
        String normalizedType = type == null ? "" : type.trim().toUpperCase(java.util.Locale.ROOT);
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        fields.put("title", params.getFirst("title"));
        String editPaperId = params.getFirst("editPaperId");
        String editPatentId = params.getFirst("editPatentId");
        if ("PAPER".equals(normalizedType)) {
            for (PaperFormField field : paperFormFieldService.activeFields()) {
                fields.put(field.getFieldKey(), params.getFirst(field.getFieldKey()));
            }
            List<String> selectedDomains = params.get("researchDomains");
            fields.put(gov.ssm.auth.service.ResearchDomains.FIELD_KEY, selectedDomains == null ? "" : String.join(", ", selectedDomains));
            fields.put(gov.ssm.auth.service.ResearchDomains.OTHER_FIELD_KEY, params.getFirst(gov.ssm.auth.service.ResearchDomains.OTHER_FIELD_KEY));
        } else if ("PATENT".equals(normalizedType)) {
            for (String fieldName : List.of("patentId", "patentNumber", "inventor", "filedDate", "patentFilingCountry", "status")) {
                fields.put(fieldName, params.getFirst(fieldName));
            }
            for (PatentFormField field : patentFormFieldService.activeFields()) {
                String fieldIdentity = (field.getLabel() + " " + field.getFieldKey()).toLowerCase(java.util.Locale.ROOT);
                if (fieldIdentity.contains("status")) continue;
                String fieldKey = field.getFieldKey();
                String submittedValue = params.getFirst(fieldKey);
                fields.put(fieldKey, submittedValue == null ? "" : submittedValue);
            }
        }
        try {
            if (editPaperId != null && !editPaperId.isBlank()) {
                researchSubmissionService.findEditablePaper(user.getUsername(), Long.valueOf(editPaperId));
            }
            if (editPatentId != null && !editPatentId.isBlank()) {
                researchSubmissionService.findEditablePatent(user.getUsername(), Long.valueOf(editPatentId));
            }
            researchSubmissionService.create(user.getUsername(), normalizedType, fields,
                    editPaperId == null || editPaperId.isBlank() ? null : Long.valueOf(editPaperId),
                    editPatentId == null || editPatentId.isBlank() ? null : Long.valueOf(editPatentId));
            redirectAttributes.addFlashAttribute("submissionSuccess", "Your " + normalizedType.toLowerCase(java.util.Locale.ROOT) + " information was saved.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("submissionError", exception.getMessage());
        }
        return "redirect:/workspace?type=" + ("PATENT".equals(normalizedType) ? "PATENT" : "PAPER");
    }

    @GetMapping("/forgot-password")
    public String forgotPassword() { return "forgot-password"; }

    @PostMapping("/forgot-password")
    public String requestPasswordReset(@RequestParam String email, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        try {
            passwordResetService.requestCode(email, request.getSession());
            redirectAttributes.addFlashAttribute("resetMessage", "If the address belongs to an account, a reset code has been sent.");
            return "redirect:/reset-password";
        } catch (IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("resetError", exception.getMessage());
            return "redirect:/forgot-password";
        } catch (MailException exception) {
            redirectAttributes.addFlashAttribute("resetError", "Email delivery failed. Check MAIL_HOST, MAIL_USERNAME, and MAIL_PASSWORD, then try again.");
            return "redirect:/forgot-password";
        }
    }

    @GetMapping("/reset-password")
    public String resetPassword() { return "reset-password"; }

    @PostMapping("/reset-password/resend")
    public String resendResetCode(HttpServletRequest request, RedirectAttributes redirectAttributes) {
        try {
            if (!passwordResetService.resendCode(request.getSession())) {
                redirectAttributes.addFlashAttribute("resetError", "Your reset session has expired. Enter your email address to request a new code.");
                return "redirect:/forgot-password";
            }
            redirectAttributes.addFlashAttribute("resetMessage", "A new verification code has been sent to the same email address.");
            return "redirect:/reset-password";
        } catch (IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("resetError", exception.getMessage());
            return "redirect:/reset-password";
        } catch (MailException exception) {
            redirectAttributes.addFlashAttribute("resetError", "Email delivery failed. Please try requesting a new code again.");
            return "redirect:/reset-password";
        }
    }

    @PostMapping("/reset-password/verify")
    public String verifyResetCode(@RequestParam String otp, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        if (passwordResetService.verifyCode(otp, request.getSession())) return "redirect:/reset-password/new";
        redirectAttributes.addFlashAttribute("resetError", "That code is invalid, expired, or has used all allowed attempts.");
        return "redirect:/reset-password";
    }

    @GetMapping("/reset-password/new")
    public String newPassword(HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getSession().getAttribute("passwordResetVerified")) ? "new-password" : "redirect:/forgot-password";
    }

    @PostMapping("/reset-password/new")
    public String updatePassword(@RequestParam String password, @RequestParam String confirmPassword,
            HttpServletRequest request, RedirectAttributes redirectAttributes) {
        if (!password.equals(confirmPassword)
                || password.length() < 12
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            redirectAttributes.addFlashAttribute("resetError", "Use a password between 12 and 72 characters, and make both entries match.");
            return "redirect:/reset-password/new";
        }
        if (!passwordResetService.updatePassword(password, request.getSession())) {
            redirectAttributes.addFlashAttribute("resetError", "Your reset session has expired. Request a new code.");
            return "redirect:/forgot-password";
        }
        redirectAttributes.addFlashAttribute("passwordChanged", true);
        return "redirect:/login";
    }
}
