package gov.ssm.auth.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.dao.PaperInformation;
import gov.ssm.auth.dao.PatentInformation;
import gov.ssm.auth.dao.PaperExtra;
import gov.ssm.auth.dao.PatentExtra;
import gov.ssm.auth.dao.PatentFormField;
import gov.ssm.auth.dao.PaperFormField;
import gov.ssm.auth.dto.AdminImportSummary;
import gov.ssm.auth.dto.PaperTitleSuggestion;
import gov.ssm.auth.dto.AuthorSuggestion;
import gov.ssm.auth.util.ExcelWorkbookReader;
import gov.ssm.auth.repository.AppUserRepository;
import gov.ssm.auth.repository.PaperInformationRepository;
import gov.ssm.auth.repository.PatentInformationRepository;
import gov.ssm.auth.repository.PaperExtraRepository;
import gov.ssm.auth.repository.PatentExtraRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.beans.factory.annotation.Autowired;


@Service
public class ResearchSubmissionService {
    private final PaperInformationRepository papers;
    private final PatentInformationRepository patents;
    private final AppUserRepository users;
    private final ObjectMapper objectMapper;
    private final PaperFormFieldService paperFormFieldService;
    private final PatentFormFieldService patentFormFieldService;
    private final SubmissionAccountLinkService accountLinkService;
    private final PaperExtraRepository paperExtras;
    private final PatentExtraRepository patentExtras;

    @Autowired
    public ResearchSubmissionService(PaperInformationRepository papers, PatentInformationRepository patents, AppUserRepository users, ObjectMapper objectMapper, PaperFormFieldService paperFormFieldService, PatentFormFieldService patentFormFieldService, SubmissionAccountLinkService accountLinkService, PaperExtraRepository paperExtras, PatentExtraRepository patentExtras) {
        this.papers = papers;
        this.patents = patents;
        this.users = users;
        this.objectMapper = objectMapper;
        this.paperFormFieldService = paperFormFieldService;
        this.patentFormFieldService = patentFormFieldService;
        this.accountLinkService = accountLinkService;
        this.paperExtras = paperExtras;
        this.patentExtras = patentExtras;
    }

    /** Compatibility constructor for callers that do not exercise dynamic extra fields. */
    public ResearchSubmissionService(PaperInformationRepository papers, PatentInformationRepository patents,
            AppUserRepository users, ObjectMapper objectMapper, PaperFormFieldService paperFormFieldService,
            PatentFormFieldService patentFormFieldService, SubmissionAccountLinkService accountLinkService) {
        this(papers, patents, users, objectMapper, paperFormFieldService, patentFormFieldService,
                accountLinkService, null, null);
    }

    @Transactional
    public List<Object> findForUser(String email) {
        AppUser user = userByEmail(email);
        accountLinkService.claimFor(user);
        List<Object> result = new java.util.ArrayList<>();
        List<PaperInformation> userPapers = papers.findForUser(user.getId(), user.getUsername());
        List<PatentInformation> userPatents = patents.findForUser(user.getId(), user.getUsername());
        attachPaperExtras(userPapers);
        userPapers.forEach(record -> {
            boolean isAuthor = isPaperAuthor(record, user.getUsername());
            record.setSharedWithCurrentUser(!java.util.Objects.equals(record.getUserId(), user.getId()));
            record.setEditableByCurrentUser(isAuthor);
            AppUser owner = record.getUser();
            record.setSubmittedByName(owner == null || owner.getUsername() == null || owner.getUsername().isBlank()
                    ? record.getUserEmail() : owner.getUsername());
        });
        userPatents.forEach(record -> {
            record.setSharedWithCurrentUser(!java.util.Objects.equals(record.getUserId(), user.getId()));
            record.setEditableByCurrentUser(java.util.Objects.equals(record.getUserId(), user.getId()));
            AppUser owner = record.getUser();
            record.setSubmittedByName(owner == null || owner.getUsername() == null || owner.getUsername().isBlank()
                    ? record.getUserEmail() : owner.getUsername());
        });
        attachPatentExtras(userPatents);
        result.addAll(userPapers);
        result.addAll(userPatents);
        result.sort((left, right) -> createdAt(right).compareTo(createdAt(left)));
        return result;
    }

    @Transactional(readOnly = true)
    public PaperInformation findEditablePaper(String email, Long id) {
        AppUser user = userByEmail(email);
        PaperInformation paper = papers.findById(id).orElseThrow(() -> new IllegalArgumentException("Paper submission not found."));
        attachPaperExtras(List.of(paper));
        String name = user.getUsername();
        if (!isPaperAuthor(paper, name)) throw new IllegalArgumentException("Only a listed author can edit this paper submission.");
        return paper;
    }

    @Transactional(readOnly = true)
    public Map<String, String> editablePaperFields(String email, Long id) {
        PaperInformation paper = findEditablePaper(email, id);
        return paperSuggestionFields(paper, paperFormFieldService.allFields(), paper.getFirstAuthor(), paper.getOtherAuthor());
    }

    @Transactional(readOnly = true)
    public PatentInformation findEditablePatent(String email, Long id) {
        AppUser user = userByEmail(email);
        PatentInformation patent = patents.findById(id).orElseThrow(() -> new IllegalArgumentException("Patent submission not found."));
        if (!java.util.Objects.equals(patent.getUserId(), user.getId()))
            throw new IllegalArgumentException("Only the submitter can edit this patent submission.");
        attachPatentExtras(List.of(patent));
        return patent;
    }

    @Transactional
    public List<Object> findForDashboard(String email) {
        AppUser user = userByEmail(email);
        String profileName = user.getUsername();
        List<PaperInformation> allPapers = papers.findAllByOrderByCreatedAtDesc();
        attachPaperExtras(allPapers);
        List<PatentInformation> userPatents = patents.findForUser(user.getId(), user.getUsername());
        userPatents.forEach(record -> record.setSharedWithCurrentUser(!java.util.Objects.equals(record.getUserId(), user.getId())));
        attachPatentExtras(userPatents);
        List<Object> result = new ArrayList<>();
        if (profileName != null && !profileName.isBlank()) {
            allPapers.stream().filter(paper -> samePersonInList(profileName, paper.getFirstAuthor())
                    || samePersonInList(profileName, paper.getOtherAuthor())
                    || paper.getDynamicFields().entrySet().stream()
                            .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).contains("author"))
                            .anyMatch(entry -> samePersonInList(profileName, entry.getValue())))
                    .forEach(result::add);
        }
        result.addAll(userPatents);
        result.sort((left, right) -> createdAt(right).compareTo(createdAt(left)));
        return result;
    }

    private boolean samePersonInList(String profileName, String authors) {
        if (authors == null || authors.isBlank()) return false;
        return java.util.Arrays.stream(authors.split("[,;\\n]+"))
                .anyMatch(author -> samePerson(profileName, author));
    }

    private boolean samePerson(String left, String right) {
        if (left == null || right == null) return false;
        List<String> leftTokens = nameTokens(left);
        List<String> rightTokens = nameTokens(right);
        if (leftTokens.isEmpty() || rightTokens.isEmpty()) return false;
        if (leftTokens.size() != rightTokens.size()) return false;
        List<String> unmatched = new ArrayList<>(rightTokens);
        for (String a : leftTokens) {
            int match = -1;
            for (int index = 0; index < unmatched.size(); index++) {
                String b = unmatched.get(index);
                if (a.equals(b) || (a.length() == 1 && b.startsWith(a)) || (b.length() == 1 && a.startsWith(b))) {
                    match = index;
                    break;
                }
            }
            if (match < 0) return false;
            unmatched.remove(match);
        }
        return true;
    }

    private List<String> nameTokens(String name) {
        return java.util.Arrays.stream(name.toLowerCase(Locale.ROOT).split("[^\\p{Alnum}]+"))
                .filter(token -> !token.isBlank()).toList();
    }

    @Transactional
    public boolean deleteForUser(String email, String type, Long submissionId) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalizedType.equals("PAPER") && !normalizedType.equals("PATENT")) {
            throw new IllegalArgumentException("Unknown submission type.");
        }
        AppUser user = userByEmail(email);
        accountLinkService.claimFor(user);
        int deleted;
        if (normalizedType.equals("PAPER")) {
            PaperInformation paper = papers.findById(submissionId).orElse(null);
            if (paper == null) return false;
            attachPaperExtras(List.of(paper));
            if (!java.util.Objects.equals(paper.getUserId(), user.getId())
                    && !isPaperAuthor(paper, user.getUsername())) return false;
            deleted = papers.deleteAnyById(submissionId);
        } else {
            deleted = patents.deleteOwnedById(submissionId, user.getId());
        }
        return deleted > 0;
    }

    @Transactional
    public boolean deleteAny(String type, Long submissionId) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalizedType.equals("PAPER") && !normalizedType.equals("PATENT")) {
            throw new IllegalArgumentException("Unknown submission type.");
        }
        int deleted = normalizedType.equals("PAPER")
                ? papers.deleteAnyById(submissionId)
                : patents.deleteAnyById(submissionId);
        return deleted > 0;
    }

    @Transactional(readOnly = true)
    public List<PaperTitleSuggestion> suggestPaperTitles(String email, String query) {
        String cleanQuery = query == null ? "" : query.trim();
        if (email == null || cleanQuery.length() < 2 || cleanQuery.length() > 200) return List.of();
        Map<String, PaperTitleSuggestion> suggestions = new java.util.LinkedHashMap<>();
        List<PaperInformation> matchingPapers = papers.findTitleSuggestions(cleanQuery, email.trim(), PageRequest.of(0, 24));
        attachPaperExtras(matchingPapers);
        List<PaperFormField> configuredFields = paperFormFieldService.allFields();
        for (PaperInformation paper : matchingPapers) {
            String firstAuthor = paper.getFirstAuthor();
            String otherAuthors = paper.getOtherAuthor();
            if (firstAuthor == null || firstAuthor.isBlank() || otherAuthors == null || otherAuthors.isBlank()) {
                try {
                    var details = objectMapper.readTree(paper.getDetailsJson());
                    if (firstAuthor == null || firstAuthor.isBlank()) firstAuthor = details.path("firstAuthor").asText("");
                    if (otherAuthors == null || otherAuthors.isBlank()) otherAuthors = details.path("otherAuthors").asText("");
                    for (PaperFormField field : configuredFields) {
                        String label = field.getLabel().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
                        if ((firstAuthor == null || firstAuthor.isBlank()) && label.startsWith("first author")) {
                            firstAuthor = details.path(field.getFieldKey()).asText("");
                        }
                        if ((otherAuthors == null || otherAuthors.isBlank()) && label.startsWith("other author")) {
                            otherAuthors = details.path(field.getFieldKey()).asText("");
                        }
                    }
                } catch (Exception ignored) { }
            }
            Map<String, String> formFields = paperSuggestionFields(paper, configuredFields, firstAuthor, otherAuthors);
            PaperTitleSuggestion suggestion = new PaperTitleSuggestion(paper.getTitle(), firstAuthor, otherAuthors, formFields);
            suggestions.putIfAbsent(paper.getTitle().trim().toLowerCase(Locale.ROOT), suggestion);
            if (suggestions.size() == 8) break;
        }
        return List.copyOf(suggestions.values());
    }

    private Map<String, String> paperSuggestionFields(PaperInformation paper, List<PaperFormField> configuredFields,
            String firstAuthor, String otherAuthors) {
        Map<String, String> values = new LinkedHashMap<>();
        values.putAll(paper.getDynamicFields());
        values.put("title", paper.getTitle());
        putField(values, "paperId", paper.getPaperId());
        putField(values, "paperBelongsToDomains", paper.getPaperBelongsToDomains());
        putField(values, "researchDomains", paper.getPaperBelongsToDomains());
        putField(values, "paperName", paper.getPaperName());
        putField(values, "venue", paper.getPaperName());
        putField(values, "publicationName", paper.getPublicationName());
        putField(values, "publication", paper.getPublicationName());
        putField(values, "category", paper.getCategory());
        putField(values, "publicationYear", paper.getPublicationYear() == null ? null : paper.getPublicationYear().toString());
        putField(values, "publicationMonth", paper.getPublicationMonthValue());
        putField(values, "firstAuthor", firstAuthor);
        putField(values, "otherAuthors", otherAuthors);

        try {
            var details = objectMapper.readTree(paper.getDetailsJson());
            details.fields().forEachRemaining(entry -> {
                if (entry.getValue().isValueNode()) values.putIfAbsent(entry.getKey(), entry.getValue().asText(""));
            });
        } catch (Exception ignored) { }

        for (PaperFormField field : configuredFields) {
            String label = field.getLabel().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
            String value = values.get(field.getFieldKey());
            if (value == null || value.isBlank()) {
                String normalizedKey = field.getFieldKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                String normalizedLabel = field.getLabel().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                value = values.entrySet().stream()
                        .filter(entry -> {
                            String candidateKey = entry.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                            return candidateKey.equals(normalizedKey) || (!normalizedLabel.isBlank() && candidateKey.endsWith(normalizedLabel));
                        })
                        .map(Map.Entry::getValue)
                        .filter(candidate -> candidate != null && !candidate.isBlank())
                        .findFirst().orElse(null);
            }
            if (value == null || value.isBlank()) {
                if (label.startsWith("first author")) value = firstAuthor;
                else if (label.startsWith("other author")) value = otherAuthors;
                else if (label.startsWith("publication name")) value = paper.getPublicationName();
                else if (label.equals("category")) {
                    value = values.entrySet().stream()
                            .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains("category"))
                            .map(Map.Entry::getValue)
                            .filter(candidate -> candidate != null && !candidate.isBlank())
                            .findFirst().orElse(paper.getCategory());
                }
                else if (label.contains("month") && label.contains("year")) value = paper.getPublicationYear() == null ? null : paper.getPublicationYear().toString();
                else if (label.startsWith("name ") || label.contains("conference") || label.contains("journal")) value = paper.getPaperName();
                else if (label.contains("domain")) value = paper.getPaperBelongsToDomains();
            }
            putField(values, field.getFieldKey(), value);
        }
        values.values().removeIf(value -> value == null);
        return values;
    }

    private void putField(Map<String, String> values, String key, String value) {
        if (value != null) values.put(key, value);
    }

    @Transactional(readOnly = true)
    public List<gov.ssm.auth.dto.PatentTitleSuggestion> suggestPatentTitles(String email, String query) {
        String cleanQuery = query == null ? "" : query.trim();
        if (email == null || cleanQuery.length() < 2 || cleanQuery.length() > 200) return List.of();
        Map<String, gov.ssm.auth.dto.PatentTitleSuggestion> suggestions = new java.util.LinkedHashMap<>();
        List<PatentInformation> matches = patents.findTitleSuggestions(cleanQuery, PageRequest.of(0, 24));
        attachPatentExtras(matches);
        for (PatentInformation patent : matches) {
            String title = patent.getTitle();
            if (title == null || title.isBlank()) continue;
            suggestions.putIfAbsent(title.trim().toLowerCase(Locale.ROOT),
                    new gov.ssm.auth.dto.PatentTitleSuggestion(title.trim(), patent.toFieldMap()));
            if (suggestions.size() == 8) break;
        }
        return List.copyOf(suggestions.values());
    }

    @Transactional(readOnly = true)
    public List<AuthorSuggestion> suggestAuthors(String email, String query) {
        String cleanQuery = query == null ? "" : query.trim();
        if (email == null || cleanQuery.length() > 100) return List.of();
        Map<String, AuthorSuggestion> suggestions = new java.util.LinkedHashMap<>();
        if (cleanQuery.length() >= 1) {
            users.findAuthorNameSuggestions(cleanQuery, PageRequest.of(0, 50)).forEach(user -> {
                String name = user.getUsername() == null ? "" : user.getUsername().trim();
                String accountEmail = user.getEmail() == null ? "" : user.getEmail().trim();
                if (name.isBlank() && accountEmail.contains("@")) name = accountEmail.substring(0, accountEmail.indexOf('@'));
                if (name.isBlank()) return;
                suggestions.putIfAbsent(name.toLowerCase(Locale.ROOT),
                        new AuthorSuggestion(name, accountEmail));
            });
        }
        users.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            String userEmail = user.getEmail() == null ? "" : user.getEmail().trim();
            String name = user.getUsername() == null ? "" : user.getUsername().trim();
            if (name.isBlank() && userEmail.contains("@")) name = userEmail.substring(0, userEmail.indexOf('@'));
            // Always include the signed-in account so its name is available even
            // when the stored username and email do not match the typed text.
            if (!name.isBlank()) {
                suggestions.put(name.toLowerCase(Locale.ROOT), new AuthorSuggestion(name, userEmail));
            }
        });
        // Read the author name from the account table by its actual login column.
        // This also covers deployments where the legacy email mapping differs.
        users.findAuthorUsernameByMailId(email.trim()).ifPresent(name -> {
            String cleanName = name.trim();
            if (!cleanName.isBlank()) {
                suggestions.put(cleanName.toLowerCase(Locale.ROOT), new AuthorSuggestion(cleanName, email.trim()));
            }
        });
        if (cleanQuery.length() >= 2) {
            papers.findAuthorSuggestions(cleanQuery, PageRequest.of(0, 50)).stream()
                    .map(String::trim)
                    .filter(name -> !name.isBlank())
                    .forEach(name -> suggestions.putIfAbsent(name.toLowerCase(Locale.ROOT), new AuthorSuggestion(name, "")));
        }
        return suggestions.values().stream().limit(50).toList();
    }

    @Transactional
    public void create(String email, String type, LinkedHashMap<String, String> fields) {
        create(email, type, fields, null);
    }

    @Transactional
    public void create(String email, String type, LinkedHashMap<String, String> fields, Long editPatentId) {
        create(email, type, fields, null, editPatentId);
    }

    @Transactional
    public void create(String email, String type, LinkedHashMap<String, String> fields, Long editPaperId, Long editPatentId) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalizedType.equals("PAPER") && !normalizedType.equals("PATENT")) throw new IllegalArgumentException("Unknown submission type.");
        String title = fields.getOrDefault("title", "").trim();
        if (title.isBlank()) throw new IllegalArgumentException((normalizedType.equals("PAPER") ? "Paper title" : "Patent title") + " is required.");
        if (title.length() > 200) throw new IllegalArgumentException((normalizedType.equals("PAPER") ? "Paper title" : "Patent title") + " must be 200 characters or fewer.");
        fields.replaceAll((key, value) -> value == null ? "" : value.trim());
        if (normalizedType.equals("PAPER")) {
            validateResearchDomains(fields);
            paperFormFieldService.activeFields().forEach(field -> {
                String value = fields.getOrDefault(field.getFieldKey(), "").trim();
                validateDynamicField(field.getLabel(), field.getInputType(), field.getOptions(), field.isRequired(), value);
                fields.put(field.getFieldKey(), value);
            });
            mapPaperAuthorFields(fields);
            if (hasDisallowedAuthorConjunction(fields.getOrDefault("otherAuthors", ""))) {
                throw new IllegalArgumentException("Other authors: separate multiple names with commas (do not use 'and' or '&').");
            }
        } else {
            validatePatentFields(fields);
            patentFormFieldService.activeFields().forEach(field -> {
                String fieldIdentity = (field.getLabel() + " " + field.getFieldKey()).toLowerCase(Locale.ROOT);
                if (fieldIdentity.contains("status")) return;
                String value = fields.getOrDefault(field.getFieldKey(), "").trim();
                validateDynamicField(field.getLabel(), field.getInputType(), field.getOptions(), field.isRequired(), value);
                fields.put(field.getFieldKey(), value);
            });
        }
        AppUser user = userByEmail(email);
        if (normalizedType.equals("PAPER")) {
            String submitterName = user.getUsername();
            if (submitterName == null || submitterName.isBlank()) {
                String address = user.getEmail();
                submitterName = address != null && address.contains("@") ? address.substring(0, address.indexOf('@')) : address;
            }
            if (editPaperId == null && !samePersonInList(submitterName, fields.getOrDefault("firstAuthor", ""))
                    && !samePersonInList(submitterName, fields.getOrDefault("otherAuthors", ""))) {
                throw new IllegalArgumentException("Add your profile name (" + submitterName
                        + ") to First author or Other authors before submitting this paper.");
            }
            PaperInformation existingPaper = editPaperId == null
                    ? papers.findFirstByPaperTitleIgnoreCaseOrderByIdAsc(title).orElse(null)
                    : papers.findById(editPaperId).orElseThrow(() -> new IllegalArgumentException("Paper submission not found."));
            if (existingPaper != null) {
                attachPaperExtras(List.of(existingPaper));
                if (!isPaperAuthor(existingPaper, submitterName)) {
                    throw new IllegalArgumentException("Only a listed author can edit this paper submission.");
                }
                Map<String, String> updatedFields = new LinkedHashMap<>(existingPaper.getDynamicFields());
                updatedFields.putAll(fields);
                existingPaper.applyExistingSubmissionFields(updatedFields);
                existingPaper.addOtherAuthorIfMissing(user.getUsername());
                existingPaper.setUpdatedBy(accountDisplayName(user));
                papers.save(existingPaper);
                if (paperExtras != null) {
                    paperExtras.deleteAllByPaper_Id(existingPaper.getId());
                    savePaperExtras(existingPaper, updatedFields);
                }
                return;
            }
            if (hasMultipleAuthors(fields.getOrDefault("firstAuthor", ""))) {
                throw new IllegalArgumentException("Only one name is allowed in First author. Add extra names in Other authors.");
            }
            PaperInformation record = new PaperInformation(user, title, "{}");
            record.applyFields(fields);
            record.setUpdatedBy(accountDisplayName(user));
            PaperInformation saved = papers.save(record);
            savePaperExtras(saved, fields);
        } else {
            PatentInformation record;
            if (editPatentId != null) {
                record = findEditablePatent(email, editPatentId);
                record.getPendingExtras().forEach(fields::putIfAbsent);
                if (patentExtras != null) patentExtras.deleteAllByPatent_Id(record.getId());
            } else {
                record = new PatentInformation(user, title, "{}");
            }
            record.applyFields(fields);
            PatentInformation saved = patents.save(record);
            savePatentExtras(saved, fields);
        }
    }

    private boolean isPaperAuthor(PaperInformation paper, String name) {
        if (paper == null || name == null || name.isBlank()) return false;
        if (samePersonInList(name, paper.getFirstAuthor()) || samePersonInList(name, paper.getOtherAuthor())) return true;
        return paper.getDynamicFields().entrySet().stream()
                .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).contains("author"))
                .anyMatch(entry -> samePersonInList(name, entry.getValue()));
    }

    private void validatePatentFields(LinkedHashMap<String, String> fields) {
        String patentId = fields.getOrDefault("patentId", "");
        if (patentId.length() > 255) {
            throw new IllegalArgumentException("Patent ID must be 255 characters or fewer.");
        }
        String patentNumber = fields.getOrDefault("patentNumber", "");
        if (patentNumber.length() > 255) {
            throw new IllegalArgumentException("Patent Number must be 255 characters or fewer.");
        }
        String inventor = fields.getOrDefault("inventor", "");
        if (inventor.isBlank()) {
            throw new IllegalArgumentException("Inventor is required for a patent submission.");
        }
        if (inventor.length() > 2000) {
            throw new IllegalArgumentException("Inventor must be 2000 characters or fewer.");
        }
        String filedDate = fields.getOrDefault("filedDate", "");
        if (!filedDate.isBlank()) {
            LocalDate parsedDate;
            try {
                parsedDate = LocalDate.parse(filedDate);
            } catch (DateTimeParseException exception) {
                throw new IllegalArgumentException("Filed Date must be a valid date (YYYY-MM-DD).");
            }
            if (parsedDate.getYear() < 1900) {
                throw new IllegalArgumentException("Filed Date year must be 1900 or later.");
            }
            if (parsedDate.isAfter(LocalDate.now())) {
                throw new IllegalArgumentException("Filed Date cannot be in the future.");
            }
        }
        String country = fields.getOrDefault("patentFilingCountry", "");
        if (country.isBlank()) {
            throw new IllegalArgumentException("Patent filing country is required.");
        }
        if (country.length() > 255) {
            throw new IllegalArgumentException("Patent filing country must be 255 characters or fewer.");
        }
        String status = fields.getOrDefault("status", "");
        if (!Set.of("Filed / application submitted", "Pending / under examination", "Granted / patent approved").contains(status)) {
            throw new IllegalArgumentException("Choose a patent status.");
        }
    }

    private void validateDynamicField(String label, String inputType, List<String> options, boolean required, String value) {
        if (required && value.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        if (value.isBlank()) return;
        if (value.length() > 2000) {
            throw new IllegalArgumentException(label + " must be 2000 characters or fewer.");
        }
        String type = inputType == null ? "TEXT" : inputType.trim().toUpperCase(Locale.ROOT);
        switch (type) {
            case "SELECT" -> {
                if (!options.contains(value)) {
                    throw new IllegalArgumentException("Select a valid option for " + label + ".");
                }
            }
            case "EMAIL" -> {
                if (!value.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                    throw new IllegalArgumentException("Enter a valid email address for " + label + ".");
                }
            }
            case "NUMBER" -> {
                if (!value.matches("^-?\\d+(\\.\\d+)?$")) {
                    throw new IllegalArgumentException("Enter a valid number for " + label + ".");
                }
            }
            case "DATE" -> {
                LocalDate parsed;
                try {
                    parsed = LocalDate.parse(value);
                } catch (DateTimeParseException exception) {
                    throw new IllegalArgumentException(label + " must be a valid date (YYYY-MM-DD).");
                }
                if (parsed.getYear() < 1900 || parsed.getYear() > 2100) {
                    throw new IllegalArgumentException(label + " year must be between 1900 and 2100.");
                }
            }
            case "MONTH" -> {
                java.time.YearMonth parsed;
                try {
                    parsed = java.time.YearMonth.parse(value);
                } catch (DateTimeParseException exception) {
                    throw new IllegalArgumentException(label + " must be a valid month and year (YYYY-MM).");
                }
                if (parsed.getYear() < 1900 || parsed.getYear() > 2100) {
                    throw new IllegalArgumentException(label + " year must be between 1900 and 2100.");
                }
            }
            default -> { }
        }
    }

    private boolean hasDisallowedAuthorConjunction(String value) {
        if (value == null || value.isBlank()) return false;
        return value.contains("&") || value.matches("(?is).*\\band\\b.*");
    }

    private boolean hasMultipleAuthors(String value) {
        if (value == null || value.isBlank()) return false;
        return value.contains(",") || value.contains(";") || value.contains("&")
                || value.contains("\n") || value.contains("\r")
                || value.matches("(?is).*\\band\\b.*");
    }

    private void mapPaperAuthorFields(Map<String, String> fields) {
        for (PaperFormField field : paperFormFieldService.activeFields()) {
            String normalizedLabel = field.getLabel().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
            String normalizedKey = field.getFieldKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
            String targetKey = null;
            if (normalizedKey.equals("firstauthor") || normalizedLabel.startsWith("first author")) targetKey = "firstAuthor";
            else if (normalizedKey.equals("otherauthor") || normalizedKey.equals("otherauthors")
                    || normalizedLabel.startsWith("other author")) targetKey = "otherAuthors";
            if (targetKey != null) {
                String value = fields.remove(field.getFieldKey());
                if (value != null) fields.putIfAbsent(targetKey, value);
            }
        }
    }

    private void savePaperExtras(PaperInformation record, Map<String, String> fields) {
        if (paperExtras == null) return;
        Set<String> fixed = Set.of("title", "paperTitle", "paper_title", "paperId", "paper_id", "researchDomains", "researchDomainOther",
                "paperBelongsToDomains", "paper_belongs_to_domains", "paperName", "paper_name", "venue", "publicationName", "publication_name", "publication",
                "category", "publicationYear", "publication_year", "publicationMonth", "firstAuthor", "first_author",
                "otherAuthor", "other_author", "otherAuthors");
        paperExtras.saveAll(fields.entrySet().stream().filter(entry -> !fixed.contains(entry.getKey()))
                .map(entry -> new PaperExtra(record, entry.getKey(), quoteJson(entry.getValue()))).toList());
    }

    private void savePatentExtras(PatentInformation record, Map<String, String> fields) {
        if (patentExtras == null) return;
        Set<String> fixed = Set.of("title", "patentTitle", "patent_title", "patentId", "patent_id", "patentNumber", "patent_number",
                "inventor", "inventors", "filedDate", "filed_date", "country", "patentFilingCountry", "patent_filing_country", "status");
        patentExtras.saveAll(fields.entrySet().stream().filter(entry -> !fixed.contains(entry.getKey()))
                .map(entry -> new PatentExtra(record, entry.getKey(), quoteJson(entry.getValue()))).toList());
    }

    private String quoteJson(String value) {
        try { return objectMapper.writeValueAsString(value == null ? "" : value); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("Unable to encode extra field.", exception); }
    }

    private void attachPaperExtras(List<PaperInformation> records) {
        if (records.isEmpty() || paperExtras == null) return;
        Map<Long, Map<String, String>> byRecord = new java.util.HashMap<>();
        paperExtras.findAllByPaperIdIn(records.stream().map(PaperInformation::getId).toList()).forEach(extra -> {
            String value;
            try { value = objectMapper.readTree(extra.getFieldValue()).asText(extra.getFieldValue()); }
            catch (Exception ignored) { value = extra.getFieldValue(); }
            byRecord.computeIfAbsent(extra.getPaper().getId(), unused -> new LinkedHashMap<>()).put(extra.getFieldName(), value);
        });
        records.forEach(record -> record.setDynamicFields(byRecord.getOrDefault(record.getId(), Map.of())));
    }

    @Transactional(readOnly = true)
    public void attachExtras(List<?> records, String type) {
        if ("PAPER".equalsIgnoreCase(type)) {
            @SuppressWarnings("unchecked") List<PaperInformation> papers = (List<PaperInformation>) records;
            attachPaperExtras(papers);
        } else {
            @SuppressWarnings("unchecked") List<PatentInformation> patents = (List<PatentInformation>) records;
            attachPatentExtras(patents);
        }
    }

    private void attachPatentExtras(List<PatentInformation> records) {
        if (records.isEmpty() || patentExtras == null) return;
        Map<Long, Map<String, String>> byRecord = new java.util.HashMap<>();
        patentExtras.findAllByPatentIdIn(records.stream().map(PatentInformation::getId).toList()).forEach(extra -> {
            String value;
            try { value = objectMapper.readTree(extra.getFieldValue()).asText(extra.getFieldValue()); }
            catch (Exception ignored) { value = extra.getFieldValue(); }
            byRecord.computeIfAbsent(extra.getPatent().getId(), unused -> new LinkedHashMap<>()).put(extra.getFieldName(), value);
        });
        records.forEach(record -> record.setDynamicFields(byRecord.getOrDefault(record.getId(), Map.of())));
    }

    private void validateResearchDomains(LinkedHashMap<String, String> fields) {
        String selectedValue = fields.getOrDefault(ResearchDomains.FIELD_KEY, "");
        List<String> selected = selectedValue.isBlank() ? List.of() : java.util.Arrays.stream(selectedValue.split("\\s*,\\s*"))
                .map(String::trim).filter(value -> !value.isBlank()).distinct().toList();
        if (selected.stream().anyMatch(value -> !ResearchDomains.options().contains(value))) {
            throw new IllegalArgumentException("Select valid research domains.");
        }
        String other = fields.getOrDefault(ResearchDomains.OTHER_FIELD_KEY, "").trim();
        if (other.length() > 200) throw new IllegalArgumentException("Other research domain must be 200 characters or fewer.");
        if (selected.contains(ResearchDomains.OTHER) && other.isBlank()) {
            throw new IllegalArgumentException("Specify the other research domain you selected.");
        }
        if (!selected.contains(ResearchDomains.OTHER)) other = "";
        fields.put(ResearchDomains.FIELD_KEY, String.join(", ", selected));
        fields.put(ResearchDomains.OTHER_FIELD_KEY, other);
    }

    @Transactional
    public int importWorkbook(String email, String type, byte[] workbook) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalizedType.equals("PAPER") && !normalizedType.equals("PATENT")) {
            throw new IllegalArgumentException("Choose Paper or Patent before importing the workbook.");
        }
        List<Map<String, String>> rows = ExcelWorkbookReader.read(workbook);
        List<PaperFormField> paperFields = normalizedType.equals("PAPER") ? paperFormFieldService.activeFields() : List.of();
        List<PatentFormField> patentFields = normalizedType.equals("PATENT") ? patentFormFieldService.activeFields() : List.of();
        validateImportHeaders(rows.get(0).keySet(), normalizedType, paperFields, patentFields);
        int saved = 0;
        for (int index = 0; index < rows.size(); index++) {
            Map<String, String> row = rows.get(index);
            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("title", findValue(row, "title", normalizedType.equals("PAPER") ? "paper title" : "patent title"));
            if (normalizedType.equals("PAPER")) {
                for (PaperFormField field : paperFields) {
                    fields.put(field.getFieldKey(), importFieldValue(row, field.getLabel(), field.getFieldKey(), field.getInputType()));
                }
            } else {
                for (PatentFormField field : patentFields) {
                    fields.put(field.getFieldKey(), importFieldValue(row, field.getLabel(), field.getFieldKey(), field.getInputType()));
                }
            }
            try {
                create(email, normalizedType, fields);
                saved++;
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Excel data row " + (index + 2) + ": " + exception.getMessage(), exception);
            }
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Map<String, String>> previewWorkbook(String type, byte[] workbook) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalizedType.equals("PAPER")) throw new IllegalArgumentException("Excel form preview is available for paper information.");
        List<Map<String, String>> rows = ExcelWorkbookReader.read(workbook);
        List<PaperFormField> configuredFields = paperFormFieldService.activeFields();
        validateImportHeaders(rows.get(0).keySet(), normalizedType, configuredFields, List.of());
        List<Map<String, String>> preview = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            Map<String, String> row = rows.get(index);
            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("title", findValue(row, "title", "paper title"));
            fields.put(ResearchDomains.FIELD_KEY, findValue(row, "research domains", "paper belongs to domains", "domains"));
            fields.put(ResearchDomains.OTHER_FIELD_KEY, findValue(row, "research domain other", "other domain"));
            for (PaperFormField field : configuredFields) {
                String value = importFieldValue(row, field.getLabel(), field.getFieldKey(), field.getInputType());
                fields.put(field.getFieldKey(), value);
            }
            preview.add(Map.copyOf(fields));
        }
        return List.copyOf(preview);
    }

    @Transactional
    public AdminImportSummary importAdminWorkbook(String type, byte[] workbook) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalizedType.equals("PAPER") && !normalizedType.equals("PATENT")) {
            throw new IllegalArgumentException("Choose Paper information or Patent information for this import.");
        }
        ExcelWorkbookReader.Workbook sheet = ExcelWorkbookReader.readWorkbook(workbook,
                normalizedType.equals("PAPER") ? "Paper Information" : "Patent Information");
        if (sheet.headerRowNumber() != 1) throw new IllegalArgumentException("Column headings must be on the first row of the worksheet.");
        List<PaperFormField> paperFields = normalizedType.equals("PAPER") ? paperFormFieldService.activeFields() : List.of();
        List<PatentFormField> patentFields = normalizedType.equals("PATENT") ? patentFormFieldService.activeFields() : List.of();
        validateAdminImportHeaders(sheet.headers(), normalizedType);

        List<PaperInformation> newPapers = new ArrayList<>();
        List<PatentInformation> newPatents = new ArrayList<>();
        List<AdminImportSummary.SkippedRow> skipped = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        int linked = 0;
        int pending = 0;
        int withoutSubmitterEmail = 0;
        for (ExcelWorkbookReader.Row excelRow : sheet.rows()) {
            Map<String, String> row = excelRow.values();
            String userEmail = findAdminEmail(row);
            String title = normalizedType.equals("PAPER") ? exactValue(row, "Paper title") : exactValue(row, "Patent title");
            if (userEmail.isBlank() && normalizedType.equals("PATENT")) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), "User Email is required."));
                continue;
            }
            userEmail = userEmail.trim().toLowerCase(Locale.ROOT);
            if (!userEmail.isBlank() && (userEmail.length() > 254 || !userEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), "User Email must be a valid email address."));
                continue;
            }
            if (title.isBlank() && normalizedType.equals("PAPER")) {
                boolean hasPaperDetails = row.entrySet().stream()
                        .filter(entry -> !entry.getKey().trim().equalsIgnoreCase("User Email")
                                && !entry.getKey().trim().equalsIgnoreCase("Paper title"))
                        .anyMatch(entry -> entry.getValue() != null && !entry.getValue().trim().isBlank());
                // Ignore email-only rows; preserve rows containing paper data with an explicit placeholder title.
                if (!hasPaperDetails) continue;
                title = "Untitled paper (Excel row " + excelRow.rowNumber() + ")";
            }
            if (title.isBlank() || title.length() > 200) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), (normalizedType.equals("PAPER") ? "Paper title" : "Patent title") + " must be 200 characters or fewer."));
                continue;
            }

            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("title", title.trim());
            List<? extends Object> configuredFields = normalizedType.equals("PAPER") ? paperFields : patentFields;
            boolean invalid = false;
            for (Object configured : configuredFields) {
                String label;
                String key;
                String inputType;
                boolean required;
                if (configured instanceof PaperFormField field) {
                    label = field.getLabel(); key = field.getFieldKey(); inputType = field.getInputType(); required = field.isRequired();
                } else {
                    PatentFormField field = (PatentFormField) configured;
                    label = field.getLabel(); key = field.getFieldKey(); inputType = field.getInputType(); required = field.isRequired();
                }
                String value = findAdminFieldValue(row, label).trim();
                if (required && value.isBlank()
                        && !(normalizedType.equals("PAPER") && "MONTH".equalsIgnoreCase(inputType))) {
                    skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), label + " is required."));
                    invalid = true;
                    break;
                }
                if (configured instanceof PaperFormField paperField && !"category".equalsIgnoreCase(label.trim())
                        && !"category".equalsIgnoreCase(key.trim()) && "SELECT".equalsIgnoreCase(inputType)
                        && !value.isBlank() && !paperField.getOptions().contains(value)) {
                    skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), "Select a valid option for " + label + "."));
                    invalid = true;
                    break;
                }
                if ("DATE".equalsIgnoreCase(inputType) || "MONTH".equalsIgnoreCase(inputType)) {
                    value = normalizeExcelDate(value, "MONTH".equalsIgnoreCase(inputType));
                }
                if (value.length() > 2000) {
                    skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), label + " must be 2000 characters or fewer."));
                    invalid = true;
                    break;
                }
                fields.put(key, value);
            }
            for (Map.Entry<String, String> core : coreImportKeys(normalizedType).entrySet()) {
                String coreValue = findValue(row, core.getKey(), core.getValue());
                if (core.getKey().equals("Publication month and year")) coreValue = normalizeExcelDate(coreValue, true);
                if (core.getKey().equals("Filed Date")) coreValue = normalizeExcelDate(coreValue, false);
                fields.putIfAbsent(core.getValue(), coreValue);
            }
            if (normalizedType.equals("PATENT") && fields.getOrDefault("inventor", "").isBlank()) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), "Inventor is required."));
                continue;
            }
            if (invalid) continue;
            if (normalizedType.equals("PAPER")) mapPaperAdminFields(fields, paperFields);

            AppUser account = userEmail.isBlank() ? null : users.findByEmailIgnoreCase(userEmail).orElse(null);
            String storedEmail = account == null ? userEmail : account.getEmail().trim().toLowerCase(Locale.ROOT);
            String dedupeValue;
            boolean databaseDuplicate;
            if (normalizedType.equals("PAPER")) {
                dedupeValue = storedEmail + "|" + title.trim().toLowerCase(Locale.ROOT);
                databaseDuplicate = userEmail.isBlank()
                        ? papers.existsByTitleIgnoreCase(title.trim())
                        : account != null && papers.existsByEmailAndTitleIgnoreCase(storedEmail, title.trim());
            } else {
                String patentNumber = fields.entrySet().stream()
                        .filter(entry -> entry.getKey().equals("patentNumber"))
                        .map(Map.Entry::getValue).findFirst().orElse("").trim();
                String duplicateValue = patentNumber.isBlank() ? title.trim() : patentNumber;
                dedupeValue = storedEmail + "|" + (patentNumber.isBlank() ? "title:" : "number:") + duplicateValue.toLowerCase(Locale.ROOT);
                databaseDuplicate = account == null ? false : patentNumber.isBlank()
                        ? patents.existsByEmailAndTitleIgnoreCase(storedEmail, title.trim())
                        : patents.existsByUserEmailAndPatentNumber(storedEmail, "patentNumber", patentNumber);
            }
            if (!seenKeys.add(normalizedType + "|" + dedupeValue)) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), "This record duplicates an earlier row in the workbook."));
                continue;
            }
            if (databaseDuplicate) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), normalizedType.equals("PAPER")
                        ? "A paper with this User Email and Paper title already exists."
                        : "A patent with this User Email and Patent Number or title already exists."));
                continue;
            }
            try {
                if (normalizedType.equals("PAPER")) {
                    PaperInformation record = new PaperInformation(account, userEmail.isBlank() ? null : userEmail, title.trim(), "{}", true);
                    record.applyFields(fields);
                    newPapers.add(record);
                } else {
                    PatentInformation record = new PatentInformation(account, userEmail, title.trim(), "{}", true);
                    record.applyFields(fields);
                    newPatents.add(record);
                }
                if (account != null) linked++;
                else if (userEmail.isBlank()) withoutSubmitterEmail++;
                else pending++;
            } catch (RuntimeException exception) {
                skipped.add(new AdminImportSummary.SkippedRow(excelRow.rowNumber(), "The submission values could not be saved."));
            }
        }
        if (!newPapers.isEmpty()) {
            List<PaperInformation> savedRecords = paperExtras == null ? papers.saveAll(newPapers) : papers.saveAllAndFlush(newPapers);
            for (int index = 0; index < savedRecords.size(); index++) {
                PaperInformation saved = savedRecords.get(index);
                if (paperExtras != null) paperExtras.saveAll(newPapers.get(index).getPendingExtras().entrySet().stream().map(entry -> new PaperExtra(saved, entry.getKey(), quoteJson(entry.getValue()))).toList());
            }
        }
        if (!newPatents.isEmpty()) {
            List<PatentInformation> savedRecords = patentExtras == null ? patents.saveAll(newPatents) : patents.saveAllAndFlush(newPatents);
            for (int index = 0; index < savedRecords.size(); index++) {
                PatentInformation saved = savedRecords.get(index);
                if (patentExtras != null) patentExtras.saveAll(newPatents.get(index).getPendingExtras().entrySet().stream().map(entry -> new PatentExtra(saved, entry.getKey(), quoteJson(entry.getValue()))).toList());
            }
        }
        return new AdminImportSummary(sheet.rows().size(), linked, pending, withoutSubmitterEmail,
                new AdminImportSummary.SkippedRows(skipped.size(), skipped));
    }

    public List<String> adminImportHeaders(String type) {
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        List<String> headers = new ArrayList<>();
        if (normalizedType.equals("PAPER")) {
            headers.add("User Email"); headers.add("Paper title");
            headers.addAll(List.of("Conference / journal name", "Publication name", "Publication month and year", "First author", "Other authors"));
            paperFormFieldService.activeFields().stream().map(PaperFormField::getLabel)
                    .filter(label -> !headers.contains(label)).forEach(headers::add);
        } else if (normalizedType.equals("PATENT")) {
            headers.add("User Email"); headers.add("Patent title");
            headers.addAll(List.of("Patent Number", "Inventor's", "Filed Date", "Patent Filing country", "Status"));
            patentFormFieldService.activeFields().stream().map(PatentFormField::getLabel)
                    .filter(label -> !headers.contains(label)).forEach(headers::add);
        } else {
            throw new IllegalArgumentException("Choose Paper or Patent for the template.");
        }
        return headers;
    }

    private Map<String, String> coreImportKeys(String type) {
        Map<String, String> keys = new LinkedHashMap<>();
        if (type.equals("PAPER")) {
            keys.put("Conference / journal name", "venue"); keys.put("Publication name", "publication");
            keys.put("Publication month and year", "publicationMonth"); keys.put("First author", "firstAuthor");
            keys.put("Other authors", "otherAuthors");
        } else {
            keys.put("Patent Number", "patentNumber"); keys.put("Inventor", "inventor");
            keys.put("Filed Date", "filedDate"); keys.put("Patent Filing country", "country"); keys.put("Status", "status");
        }
        return keys;
    }

    private void validateAdminImportHeaders(List<String> headers, String type) {
        List<String> expected = new ArrayList<>(adminImportHeaders(type));
        List<String> missing = new ArrayList<>();
        if (type.equals("PATENT") && !containsExactHeader(headers, "User Email")) missing.add("User Email");
        String titleHeader = type.equals("PAPER") ? "Paper title" : "Patent title";
        if (!containsExactHeader(headers, titleHeader)) missing.add(titleHeader);
        if (type.equals("PAPER")) {
            paperFormFieldService.activeFields().stream().filter(PaperFormField::isRequired)
                    .map(PaperFormField::getLabel).filter(label -> !containsExactHeader(headers, label)).forEach(missing::add);
        } else {
            patentFormFieldService.activeFields().stream().filter(PatentFormField::isRequired)
                    .map(PatentFormField::getLabel).filter(label -> !containsExactHeader(headers, label)).forEach(missing::add);
        }
        List<String> unexpected = headers.stream().filter(header -> !expected.contains(header.trim())
                && !(header.trim().equalsIgnoreCase("User Email"))
                && !(type.equals("PAPER") && header.equalsIgnoreCase("Name (Conference/Jounral/Book Chapter/Book)"))).toList();
        if (!missing.isEmpty() || !unexpected.isEmpty()) {
            List<String> errors = new ArrayList<>();
            if (!missing.isEmpty()) errors.add("Missing required columns: " + String.join(", ", missing));
            if (!unexpected.isEmpty()) errors.add("Unexpected columns: " + String.join(", ", unexpected));
            throw new IllegalArgumentException(String.join(". ", errors) + ". Download the sample template and use its exact column labels.");
        }
    }

    private boolean containsExactHeader(List<String> headers, String expected) {
        return headers.stream().anyMatch(header -> expected.equals(header.trim())
                || (expected.equals("Name (Conference/Journal/Book Chapter/Book)")
                        && header.trim().equalsIgnoreCase("Name (Conference/Jounral/Book Chapter/Book)"))
                || (expected.equals("User Email") && header.trim().equalsIgnoreCase(expected)));
    }

    private String findAdminFieldValue(Map<String, String> row, String label) {
        if (label.equalsIgnoreCase("Name (Conference/Journal/Book Chapter/Book)")) {
            return findValue(row, label, "Name (Conference/Jounral/Book Chapter/Book)");
        }
        return exactValue(row, label);
    }

    private void mapPaperAdminFields(Map<String, String> values, List<PaperFormField> configuredFields) {
        for (PaperFormField field : configuredFields) {
            String label = normalizeHeader(field.getLabel());
            String target = switch (label) {
                case "nameconferencejournalbookchapterbook", "nameconferencejounralbookchapterbook" -> "paperName";
                case "publicationname" -> "publicationName";
                case "category" -> "category";
                case "publicationmonthandyear" -> "publicationMonth";
                case "firstauthor" -> "firstAuthor";
                case "otherauthors", "otherauthorsdontuseand" -> "otherAuthors";
                default -> null;
            };
            if (target == null) continue;
            String value = values.remove(field.getFieldKey());
            if (value != null && (values.get(target) == null || values.get(target).isBlank())) values.put(target, value);
        }
    }

    private String findAdminEmail(Map<String, String> row) {
        return row.entrySet().stream().filter(entry -> entry.getKey().trim().equalsIgnoreCase("User Email"))
                .map(Map.Entry::getValue).findFirst().orElse("");
    }

    private String exactValue(Map<String, String> row, String key) {
        return row.getOrDefault(key, "");
    }

    private void validateImportHeaders(java.util.Set<String> headers, String type,
            List<PaperFormField> paperFields, List<PatentFormField> patentFields) {
        List<String> accepted = new java.util.ArrayList<>();
        accepted.add("title");
        accepted.add(type.equals("PAPER") ? "paper title" : "patent title");
        if (type.equals("PAPER")) {
            paperFields.forEach(field -> { accepted.add(field.getLabel()); accepted.add(field.getFieldKey()); });
        } else {
            patentFields.forEach(field -> { accepted.add(field.getLabel()); accepted.add(field.getFieldKey()); });
        }

        List<String> missing = new java.util.ArrayList<>();
        if (!hasHeader(headers, "title", type.equals("PAPER") ? "paper title" : "patent title")) {
            missing.add(type.equals("PAPER") ? "Paper title" : "Patent title");
        }
        if (type.equals("PAPER")) {
            paperFields.stream().filter(PaperFormField::isRequired)
                    .filter(field -> !hasHeader(headers, field.getLabel(), field.getFieldKey()))
                    .forEach(field -> missing.add(field.getLabel()));
        } else {
            patentFields.stream().filter(PatentFormField::isRequired)
                    .filter(field -> !hasHeader(headers, field.getLabel(), field.getFieldKey()))
                    .forEach(field -> missing.add(field.getLabel()));
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Missing required Excel column(s): " + String.join(", ", missing)
                    + ". Use the field label or field key as the column heading.");
        }

        List<String> unexpected = headers.stream()
                .filter(header -> accepted.stream().noneMatch(name -> normalizeHeader(name).equals(normalizeHeader(header))))
                .toList();
        if (!unexpected.isEmpty()) {
            throw new IllegalArgumentException("Unrecognized Excel column(s): " + String.join(", ", unexpected)
                    + ". For " + type.toLowerCase(Locale.ROOT) + " imports, use the title and active form field labels or keys.");
        }
        List<String> duplicates = headers.stream().filter(header -> headers.stream().anyMatch(other ->
                !header.equals(other) && normalizeHeader(header).equals(normalizeHeader(other)))).toList();
        if (!duplicates.isEmpty()) {
            throw new IllegalArgumentException("Duplicate Excel column headings: " + String.join(", ", duplicates) + ".");
        }
    }

    private boolean hasHeader(java.util.Set<String> headers, String... aliases) {
        return headers.stream().anyMatch(header -> java.util.Arrays.stream(aliases)
                .anyMatch(alias -> normalizeHeader(alias).equals(normalizeHeader(header))));
    }

    private String importFieldValue(Map<String, String> row, String label, String key, String inputType) {
        String value = findValue(row, label, key);
        if (value == null || value.isBlank()) return "";
        if ("DATE".equalsIgnoreCase(inputType) || "MONTH".equalsIgnoreCase(inputType)) {
            return normalizeExcelDate(value, "MONTH".equalsIgnoreCase(inputType));
        }
        return value;
    }

    private String findValue(Map<String, String> row, String... aliases) {
        for (String alias : aliases) {
            String normalizedAlias = normalizeHeader(alias);
            for (Map.Entry<String, String> cell : row.entrySet()) {
                if (normalizeHeader(cell.getKey()).equals(normalizedAlias)) return cell.getValue();
            }
        }
        return "";
    }

    private String normalizeHeader(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private String normalizeExcelDate(String value, boolean monthOnly) {
        String clean = value.trim();
        if (monthOnly) {
            for (String pattern : List.of("d MMMM yyyy", "d MMM yyyy")) {
                try {
                    LocalDate date = LocalDate.parse(clean, DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
                    return date.format(DateTimeFormatter.ofPattern("yyyy-MM"));
                } catch (DateTimeParseException ignored) { }
            }
            for (String pattern : List.of("MMMM yyyy", "MMM yyyy")) {
                try {
                    LocalDate date = LocalDate.parse("1 " + clean, DateTimeFormatter.ofPattern("d " + pattern, Locale.ENGLISH));
                    return date.format(DateTimeFormatter.ofPattern("yyyy-MM"));
                } catch (DateTimeParseException ignored) { }
            }
        }
        if (clean.matches("\\d+(\\.0+)?")) {
            try {
                LocalDate date = LocalDate.of(1899, 12, 30).plusDays((long) Double.parseDouble(clean));
                return monthOnly ? date.format(DateTimeFormatter.ofPattern("yyyy-MM")) : date.toString();
            } catch (RuntimeException ignored) {
                return clean;
            }
        }
        if (monthOnly && clean.matches("\\d{4}-\\d{2}")) return clean;
        if (monthOnly && clean.matches("\\d{4}-\\d{2}-\\d{2}")) return clean.substring(0, 7);
        if (clean.matches("\\d{1,2}/\\d{1,2}/\\d{4}")) {
            for (DateTimeFormatter formatter : List.of(DateTimeFormatter.ofPattern("M/d/yyyy"), DateTimeFormatter.ofPattern("d/M/yyyy"))) {
                try {
                    LocalDate date = LocalDate.parse(clean, formatter);
                    return monthOnly ? date.format(DateTimeFormatter.ofPattern("yyyy-MM")) : date.toString();
                } catch (DateTimeParseException ignored) { }
            }
        }
        return clean;
    }

    private java.time.Instant createdAt(Object row) {
        return row instanceof PaperInformation paper ? paper.getCreatedAt() : ((PatentInformation) row).getCreatedAt();
    }

    private AppUser userByEmail(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow(() -> new UsernameNotFoundException("Account not found."));
    }

    private String accountDisplayName(AppUser user) {
        if (user.getUsername() != null && !user.getUsername().isBlank()) return user.getUsername().trim();
        return user.getEmail();
    }
}
