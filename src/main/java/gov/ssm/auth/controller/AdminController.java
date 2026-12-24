package gov.ssm.auth.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import gov.ssm.auth.dto.AdminRecordView;
import gov.ssm.auth.dto.AdminImportSummary;
import gov.ssm.auth.dto.RegistrationForm;
import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.dao.PaperInformation;
import gov.ssm.auth.dao.PatentInformation;
import gov.ssm.auth.util.ExcelWorkbookWriter;
import gov.ssm.auth.util.ExcelWorkbookReader;
import gov.ssm.auth.service.PaperFormFieldService;
import gov.ssm.auth.service.PatentFormFieldService;
import gov.ssm.auth.service.ResearchSubmissionService;
import gov.ssm.auth.service.RegistrationService;
import gov.ssm.auth.service.EmailAlreadyRegisteredException;

import gov.ssm.auth.repository.AppUserRepository;
import gov.ssm.auth.repository.PaperInformationRepository;
import gov.ssm.auth.repository.PatentInformationRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ModelAttribute;
import jakarta.validation.Valid;
import org.springframework.validation.BindingResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.LinkedHashSet;

@Controller
public class AdminController {
    private static final int ADMIN_PAGE_SIZE = 10;
    private final AppUserRepository users;
    private final PaperInformationRepository papers;
    private final PatentInformationRepository patents;
    private final ObjectMapper objectMapper;
    private final PaperFormFieldService paperFormFieldService;
    private final PatentFormFieldService patentFormFieldService;
    private final ResearchSubmissionService researchSubmissionService;
    private final RegistrationService registrationService;

    public AdminController(AppUserRepository users, PaperInformationRepository papers, PatentInformationRepository patents, ObjectMapper objectMapper, PaperFormFieldService paperFormFieldService, PatentFormFieldService patentFormFieldService, ResearchSubmissionService researchSubmissionService, RegistrationService registrationService) {
        this.users = users;
        this.papers = papers;
        this.patents = patents;
        this.objectMapper = objectMapper;
        this.paperFormFieldService = paperFormFieldService;
        this.patentFormFieldService = patentFormFieldService;
        this.researchSubmissionService = researchSubmissionService;
        this.registrationService = registrationService;
    }

    @GetMapping("/adminportal")
    public String adminLogin(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        Object csrf = request.getAttribute(org.springframework.security.web.csrf.CsrfToken.class.getName());
        if (csrf instanceof org.springframework.security.web.csrf.CsrfToken csrfToken) {
            csrfToken.getToken();
        }
        return "admin-login";
    }

    @GetMapping("/admin/dashboard")
    public String dashboard(@AuthenticationPrincipal UserDetails admin, Model model) {
        model.addAttribute("adminEmail", admin.getUsername());
        model.addAttribute("paperCount", papers.countWithNonBlankTitle());
        model.addAttribute("patentCount", patents.count());
        model.addAttribute("userCount", users.count());
        try {
            model.addAttribute("analyticsJson", objectMapper.writeValueAsString(analytics()));
        } catch (Exception exception) {
            model.addAttribute("analyticsJson", "{}");
        }
        return "admin-dashboard";
    }

    @GetMapping("/admin/api/analytics")
    @ResponseBody
    public Map<String, Object> analytics() {
        List<PaperInformation> allPapers = findAllMatchingPapers("");
        researchSubmissionService.attachExtras(allPapers, "PAPER");
        List<PaperInformation> titledPapers = allPapers.stream()
                .filter(paper -> isMeaningfulPaperTitle(paper.getTitle()))
                .toList();
        long paperRecordCount = titledPapers.size();
        Map<String, Long> monthly = new java.util.TreeMap<>();
        Map<String, Long> monthlyPatents = new java.util.TreeMap<>();
        Map<String, Long> categoryMonthlyCounts = new java.util.TreeMap<>();
        Map<String, String> categoryNames = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Long> domainMonthlyCounts = new java.util.TreeMap<>();
        for (String category : List.of("National Conference", "International Conference", "Journal", "Book chapter", "Book", "Symposium")) {
            categoryNames.put(category, category);
        }
        Map<String, Long> authors = new java.util.HashMap<>();
        int currentYear = LocalDate.now().getYear();
        long publishedThisYear = 0;
        for (PaperInformation paper : titledPapers) {
            Map<String, String> details = parseDetails(paper.getDetailsJson());
            YearMonth month = publicationMonth(paper, details);
            if (month != null) {
                monthly.merge(month.toString(), 1L, Long::sum);
                if (month.getYear() == currentYear) publishedThisYear++;
                String category = paperCategory(details);
                if (category != null && !category.isBlank()) {
                    String cleanCategory = category.trim().replaceAll("\\s+", " ");
                    if ("National".equalsIgnoreCase(cleanCategory)) cleanCategory = "National Conference";
                    else if ("International".equalsIgnoreCase(cleanCategory)) cleanCategory = "International Conference";
                    final String normalizedCategory = cleanCategory;
                    String displayCategory = categoryNames.computeIfAbsent(normalizedCategory, ignored -> normalizedCategory);
                    categoryMonthlyCounts.merge(month + "|" + displayCategory, 1L, Long::sum);
                }
            }
            if (month != null) {
                for (String domain : savedResearchDomains(details)) {
                    domainMonthlyCounts.merge(month + "|" + domain, 1L, Long::sum);
                }
            }
            Set<String> authorsOnPaper = new LinkedHashSet<>();
            addAuthors(authorsOnPaper, details.getOrDefault("firstAuthor", details.get("First author")));
            addAuthors(authorsOnPaper, details.getOrDefault("otherAuthors", details.get("Other authors")));
            authorsOnPaper.forEach(author -> authors.merge(author, 1L, Long::sum));
        }
        List<PatentInformation> titledPatents = patents.findAllByOrderByCreatedAtDesc().stream()
                .filter(patent -> isMeaningfulPaperTitle(patent.getTitle()))
                .toList();
        researchSubmissionService.attachExtras(titledPatents, "PATENT");
        List<gov.ssm.auth.dao.PatentFormField> patentDateFields = patentFormFieldService.allFields().stream()
                .filter(field -> "DATE".equalsIgnoreCase(field.getInputType())
                        || "MONTH".equalsIgnoreCase(field.getInputType()))
                .sorted(java.util.Comparator.comparing((gov.ssm.auth.dao.PatentFormField field) -> {
                    String key = field.getFieldKey().toLowerCase(Locale.ROOT);
                    String label = field.getLabel().toLowerCase(Locale.ROOT);
                    return key.contains("fil") || label.contains("fil") ? 0 : 1;
                }))
                .toList();
        for (PatentInformation patent : titledPatents) {
            YearMonth month = patentMonth(parseDetails(patent.getDetailsJson()), patentDateFields);
            if (month != null) monthlyPatents.merge(month.toString(), 1L, Long::sum);
        }
        List<Map<String, Object>> monthlyRows = monthly.entrySet().stream().map(entry -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", entry.getKey()); row.put("count", entry.getValue());
            return row;
        }).toList();
        List<Map<String, Object>> topAuthors = authors.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .limit(5).map(entry -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", entry.getKey()); row.put("count", entry.getValue());
                    return row;
                }).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalPapers", paperRecordCount);
        result.put("totalPatents", titledPatents.size());
        result.put("totalRecords", paperRecordCount + patents.count());
        result.put("currentYear", currentYear);
        result.put("publishedThisYear", publishedThisYear);
        result.put("topAuthors", topAuthors);
        result.put("monthlyPublications", monthlyRows);
        result.put("paperCategories", new ArrayList<>(categoryNames.values()));
        result.put("monthlyCategoryCounts", categoryMonthlyCounts.entrySet().stream().map(entry -> {
            String[] key = entry.getKey().split("\\|", 2);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", key[0]); row.put("category", key[1]); row.put("count", entry.getValue());
            return row;
        }).toList());
        result.put("researchDomains", gov.ssm.auth.service.ResearchDomains.options());
        result.put("monthlyDomainCounts", domainMonthlyCounts.entrySet().stream().map(entry -> {
            String[] key = entry.getKey().split("\\|", 2);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", key[0]); row.put("domain", key[1]); row.put("count", entry.getValue());
            return row;
        }).toList());
        result.put("monthlyPatents", monthlyPatents.entrySet().stream().map(entry -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", entry.getKey()); row.put("count", entry.getValue());
            return row;
        }).toList());
        return result;
    }

    private YearMonth patentMonth(Map<String, String> details,
            List<gov.ssm.auth.dao.PatentFormField> dateFields) {
        for (var field : dateFields) {
            String value = details.getOrDefault(field.getFieldKey(), details.get(field.getLabel()));
            YearMonth month = parsePublicationMonth(value);
            if (month != null) return month;
        }
        for (var entry : details.entrySet()) {
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            if (key.contains("filed") || key.contains("filing")) {
                YearMonth month = parsePublicationMonth(entry.getValue());
                if (month != null) return month;
            }
        }
        return null;
    }

    private YearMonth parsePublicationMonth(String value) {
        if (value == null || value.isBlank()) return null;
        String clean = value.trim().replaceAll("\\s*\\([^)]*\\)", "").trim();
        String monthValue = clean.length() >= 7 ? clean.substring(0, 7) : clean;
        try { return YearMonth.parse(monthValue); }
        catch (DateTimeParseException ignored) { }
        for (String pattern : List.of("MMMM uuuu", "MMM uuuu", "MMMM-uuuu", "MMM-uuuu", "M-uuuu", "M/uuuu")) {
            try { return YearMonth.parse(clean, DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)); }
            catch (DateTimeParseException ignored) { }
        }
        for (DateTimeFormatter formatter : List.of(
                DateTimeFormatter.ofPattern("M/d/uuuu", Locale.ENGLISH), DateTimeFormatter.ISO_LOCAL_DATE)) {
            try { return YearMonth.from(java.time.LocalDate.parse(clean, formatter)); }
            catch (DateTimeParseException ignored) { }
        }
        return null;
    }

    private void addAuthors(Set<String> authors, String value) {
        if (value == null) return;
        for (String author : value.split("[,;\\n]+")) {
            String normalized = author.trim().replaceAll("\\s+", " ");
            if (!normalized.isEmpty()) authors.add(normalized);
        }
    }

    private boolean isMeaningfulPaperTitle(String title) {
        if (title == null) return false;
        String normalized = title.trim();
        return !normalized.isEmpty() && !normalized.equalsIgnoreCase("nil") && !normalized.equalsIgnoreCase("null");
    }

    private List<PaperInformation> findAllMatchingPapers(String query) {
        List<PaperInformation> result = new ArrayList<>();
        var page = papers.searchAdmin(query, PageRequest.of(0, 500, Sort.by(Sort.Direction.DESC, "createdAt")));
        result.addAll(page.getContent());
        while (page.hasNext()) {
            page = papers.searchAdmin(query, page.nextPageable());
            result.addAll(page.getContent());
        }
        return result;
    }

    private org.springframework.data.domain.Page<PaperInformation> latestPaperPage(List<PaperInformation> records,
            org.springframework.data.domain.Pageable pageable) {
        List<PaperInformation> latest = latestPaperRecords(records);
        int start = Math.min(Math.toIntExact(pageable.getOffset()), latest.size());
        int end = Math.min(start + pageable.getPageSize(), latest.size());
        return new PageImpl<>(latest.subList(start, end), pageable, latest.size());
    }

    private List<PaperInformation> latestPaperRecords(List<PaperInformation> records) {
        Map<String, PaperInformation> latestByTitle = new LinkedHashMap<>();
        records.stream().sorted(java.util.Comparator.comparing(PaperInformation::getCreatedAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                .thenComparing(PaperInformation::getId, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .forEach(record -> {
                    String key = record.getTitle() == null ? "" : record.getTitle().trim().toLowerCase(Locale.ROOT)
                            .replaceAll("\\s+", " ");
                    if (!key.isBlank()) latestByTitle.putIfAbsent(key, record);
                });
        return new ArrayList<>(latestByTitle.values());
    }

    private YearMonth parseMonthFilter(String value) {
        if (value == null || value.isBlank()) return null;
        try { return YearMonth.parse(value.trim()); }
        catch (DateTimeParseException ignored) { return null; }
    }

    private YearMonth publicationMonth(PaperInformation paper) {
        return publicationMonth(paper, parseDetails(paper.getDetailsJson()));
    }

    private YearMonth publicationMonth(PaperInformation paper, Map<String, String> details) {
        if (paper.getPublicationYear() != null && paper.getPublicationMonth() != null
                && paper.getPublicationMonth() >= 1 && paper.getPublicationMonth() <= 12) {
            return YearMonth.of(paper.getPublicationYear(), paper.getPublicationMonth());
        }
        return paperPublicationMonth(details);
    }

    private YearMonth paperPublicationMonth(Map<String, String> details) {
        String value = findDetailValue(details, "publicationMonth", "Publication month and year",
                "Month & Year (Conference)", "Month and year");
        if (value.isBlank()) {
            value = details.entrySet().stream()
                    .filter(entry -> {
                        String key = normalizeDetailKey(entry.getKey());
                        return key.contains("publicationmonth") || key.contains("monthyearconference")
                                || key.equals("monthyear");
                    })
                    .map(Map.Entry::getValue)
                    .filter(candidate -> candidate != null && !candidate.isBlank())
                    .findFirst().orElse("");
        }
        if (value.isBlank()) {
            value = paperFormFieldService.allFields().stream()
                    .filter(field -> "MONTH".equalsIgnoreCase(field.getInputType()))
                    .filter(field -> {
                        String label = normalizeDetailKey(field.getLabel());
                        String key = normalizeDetailKey(field.getFieldKey());
                        return label.contains("publication") || label.contains("monthyear")
                                || key.contains("publicationmonth") || key.contains("monthyear");
                    })
                    .map(field -> findDetailValue(details, field.getFieldKey(), field.getLabel()))
                    .filter(candidate -> candidate != null && !candidate.isBlank())
                    .findFirst().orElse("");
        }
        YearMonth parsed = parsePublicationMonth(value);
        if (parsed != null) return parsed;
        return parsePublicationMonth(findDetailValue(details, "publicationYear", "Publication year"));
    }

    private String paperCategory(Map<String, String> details) {
        String value = findDetailValue(details, "category", "Category");
        if (!value.isBlank()) return value;
        return details.entrySet().stream()
                .filter(entry -> normalizeDetailKey(entry.getKey()).endsWith("category"))
                .map(Map.Entry::getValue)
                .filter(candidate -> candidate != null && !candidate.isBlank())
                .findFirst().orElse("");
    }

    private Set<String> savedResearchDomains(Map<String, String> details) {
        Set<String> domains = new LinkedHashSet<>();
        String selected = details.getOrDefault(gov.ssm.auth.service.ResearchDomains.FIELD_KEY, "");
        for (String value : selected.split(",")) {
            String clean = value.trim();
            if (gov.ssm.auth.service.ResearchDomains.options().contains(clean)
                    && !gov.ssm.auth.service.ResearchDomains.OTHER.equals(clean)) domains.add(clean);
        }
        String other = details.getOrDefault(gov.ssm.auth.service.ResearchDomains.OTHER_FIELD_KEY, "").trim();
        if (selected.contains(gov.ssm.auth.service.ResearchDomains.OTHER) && !other.isBlank()) {
            domains.add(gov.ssm.auth.service.ResearchDomains.OTHER + ": " + other);
        }
        return domains;
    }

    private String findDetailValue(Map<String, String> details, String... names) {
        for (String name : names) {
            String value = details.get(name);
            if (value != null && !value.isBlank()) return value;
            String normalized = normalizeDetailKey(name);
            value = details.entrySet().stream()
                    .filter(entry -> normalizeDetailKey(entry.getKey()).equals(normalized))
                    .map(Map.Entry::getValue)
                    .filter(candidate -> candidate != null && !candidate.isBlank())
                    .findFirst().orElse(null);
            if (value != null) return value;
        }
        return "";
    }

    private String normalizeDetailKey(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @GetMapping("/admin/api/kpis")
    @ResponseBody
    public Map<String, Object> kpiData(@RequestParam String type) {
        Map<String, Object> data = buildKpiData(type);
        @SuppressWarnings("unchecked")
        List<String> columns = (List<String>) data.get("columns");
        @SuppressWarnings("unchecked")
        List<Map<String, String>> rows = (List<Map<String, String>>) data.get("records");
        data.put("columns", columns.stream().filter(column -> !isHiddenDashboardColumn(column)).toList());
        data.put("records", rows.stream().map(row -> {
            Map<String, String> visibleRow = new LinkedHashMap<>(row);
            visibleRow.keySet().removeIf(this::isHiddenDashboardColumn);
            return visibleRow;
        }).toList());
        return data;
    }

    @GetMapping("/admin/api/kpis/export")
    public ResponseEntity<byte[]> exportKpiData(@RequestParam String type,
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String fromMonth,
            @RequestParam(defaultValue = "") String toMonth) {
        Map<String, Object> data = buildKpiData(type);
        @SuppressWarnings("unchecked")
        List<String> columns = (List<String>) data.get("columns");
        @SuppressWarnings("unchecked")
        List<Map<String, String>> rows = (List<Map<String, String>>) data.get("records");
        if ("PAPER".equalsIgnoreCase(type)) {
            YearMonth from = parseMonthFilter(fromMonth);
            YearMonth to = parseMonthFilter(toMonth);
            String query = q.trim().toLowerCase(Locale.ROOT);
            Set<String> matchingRecordIds = findAllMatchingPapers("").stream()
                    .filter(record -> isMeaningfulPaperTitle(record.getTitle()))
                    .filter(record -> {
                        if (from == null && to == null) return true;
                        YearMonth published = publicationMonth(record);
                        return published != null && (from == null || !published.isBefore(from))
                                && (to == null || !published.isAfter(to));
                    })
                    .map(record -> String.valueOf(record.getId()))
                    .collect(java.util.stream.Collectors.toSet());
            rows = rows.stream().filter(row -> {
                if (from != null && to != null && from.isAfter(to)) return false;
                if (!matchingRecordIds.contains(row.get("Record ID"))) return false;
                boolean matchesQuery = query.isEmpty() || row.entrySet().stream()
                        .filter(entry -> !isHiddenDashboardColumn(entry.getKey()))
                        .map(Map.Entry::getValue)
                        .anyMatch(value -> value != null && value.toLowerCase(Locale.ROOT).contains(query));
                return matchesQuery;
            }).toList();
        }
        rows = rows.stream().map(row -> {
            Map<String, String> visibleRow = new LinkedHashMap<>(row);
            visibleRow.keySet().removeIf(this::isHiddenDashboardColumn);
            return visibleRow;
        }).toList();
        columns = columns.stream().filter(column -> !isHiddenDashboardColumn(column)).toList();
        byte[] workbook = ExcelWorkbookWriter.create(columns, rows);
        String fileName = type.toLowerCase(Locale.ROOT) + "-information.xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(workbook);
    }

    private Map<String, Object> buildKpiData(String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        List<Map<String, String>> rows = new ArrayList<>();
        String title;
        switch (normalized) {
            case "PAPER" -> {
                title = "Paper information";
                papers.findAllByOrderByCreatedAtDesc().stream().filter(record -> isMeaningfulPaperTitle(record.getTitle())).forEach(record -> {
                    Map<String, String> row = record.toFieldMap();
                    row.remove("Paper title");
                    row.remove("Paper Title");
                    Map<String, String> orderedRow = new LinkedHashMap<>();
                    orderedRow.put("Paper title", record.getTitle());
                    orderedRow.putAll(row);
                    row = orderedRow;
                    row.put("Record ID", String.valueOf(record.getId()));
                    row.put("Submitted by", record.getUserEmail());
                    row.put("Paper title", record.getTitle());
                    row.put("Submitted on", new AdminRecordView(record.getId(), submitterUsername(record.getUser()), record.getTitle(), record.getCreatedAt(), Map.of(), "{}").getCreatedAtLabel());
                    rows.add(row);
                });
            }
            case "PATENT" -> {
                title = "Patent information";
                patents.findAllByOrderByCreatedAtDesc().forEach(record -> {
                    Map<String, String> row = record.toFieldMap();
                    row.put("Record ID", String.valueOf(record.getId()));
                    row.put("Submitted by", record.getUserEmail());
                    row.put("Patent Title", record.getTitle());
                    row.put("Submitted on", new AdminRecordView(record.getId(), submitterUsername(record.getUser()), record.getTitle(), record.getCreatedAt(), Map.of(), "{}").getCreatedAtLabel());
                    rows.add(row);
                });
            }
            case "USERS" -> {
                title = "Registered users";
                users.findAll(Sort.by(Sort.Direction.ASC, "email")).forEach(account -> {
                    Map<String, String> row = new LinkedHashMap<>();
                    row.put("Account ID", String.valueOf(account.getId()));
                    row.put("C-DAC email", account.getEmail());
                    rows.add(row);
                });
            }
            case "ALL" -> {
                title = "All research submissions";
                for (String submissionType : List.of("PAPER", "PATENT")) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, String>> categoryRows = (List<Map<String, String>>) buildKpiData(submissionType).get("records");
                    for (Map<String, String> categoryRow : categoryRows) {
                        Map<String, String> combinedRow = new LinkedHashMap<>();
                        combinedRow.put("Submission type", "PAPER".equals(submissionType) ? "Paper" : "Patent");
                        categoryRow.forEach((key, value) -> {
                            if (!"Record ID".equals(key)) combinedRow.put(key, value);
                        });
                        rows.add(combinedRow);
                    }
                }
            }
            default -> throw new IllegalArgumentException("Unknown KPI category.");
        }
        Set<String> columns = new LinkedHashSet<>();
        rows.forEach(row -> columns.addAll(row.keySet()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("title", title);
        result.put("columns", new ArrayList<>(columns));
        result.put("records", rows);
        return result;
    }

    private boolean isHiddenDashboardColumn(String column) {
        return column != null && ("Record ID".equalsIgnoreCase(column.trim()) || "Topic".equalsIgnoreCase(column.trim()));
    }

    @PostMapping("/admin/api/submissions/import")
    @ResponseBody
    public ResponseEntity<AdminImportSummary> importAdminSubmissions(@RequestParam String type,
            @RequestParam("file") MultipartFile file) {
        try {
            if (file.isEmpty()) throw new IllegalArgumentException("Choose an Excel workbook to import.");
            String filename = file.getOriginalFilename();
            if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                throw new IllegalArgumentException("Upload an .xlsx Excel workbook.");
            }
            return ResponseEntity.ok(researchSubmissionService.importAdminWorkbook(type, file.getBytes()));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(importError(exception.getMessage()));
        } catch (java.io.IOException exception) {
            return ResponseEntity.badRequest().body(importError("Could not read the selected Excel workbook."));
        } catch (RuntimeException exception) {
            return ResponseEntity.internalServerError().body(importError("The server could not save the workbook records. No import was completed."));
        }
    }

    @GetMapping("/admin/api/submissions/template")
    public ResponseEntity<byte[]> downloadImportTemplate(@RequestParam String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        List<String> columns = new ArrayList<>();
        columns.addAll(researchSubmissionService.adminImportHeaders(normalized));
        byte[] workbook = ExcelWorkbookWriter.create(columns, List.of());
        String filename = normalized.toLowerCase(Locale.ROOT) + "-import-template.xlsx";
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(workbook);
    }

    private AdminImportSummary importError(String reason) {
        return new AdminImportSummary(0, 0, 0, 0,
                new AdminImportSummary.SkippedRows(1, List.of(new AdminImportSummary.SkippedRow(1, reason))));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Object handleOversizedAdminImport(MaxUploadSizeExceededException exception, HttpServletRequest request) {
        if ("/admin/users/import".equals(request.getServletPath())) {
            return "redirect:/admin/users/create?uploadTooLarge";
        }
        return ResponseEntity.status(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE)
                .body(importError("The workbook exceeds the 1 MB upload limit."));
    }

    private Map<String, String> parseDetails(String detailsJson) {
        Map<String, String> fields = new LinkedHashMap<>();
        try {
            Map<String, Object> submitted = objectMapper.readValue(detailsJson, new TypeReference<>() {});
            submitted.forEach((key, value) -> fields.put(key, value == null ? "" : value instanceof String text ? text : value.toString()));
        } catch (Exception ignored) {
            fields.put("Submitted details", detailsJson == null ? "" : detailsJson);
        }
        return fields;
    }

    @GetMapping("/admin/papers")
    public String papers(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String fromMonth, @RequestParam(defaultValue = "") String toMonth,
            @RequestParam(defaultValue = "0") int page, Model model) {
        YearMonth from = parseMonthFilter(fromMonth);
        YearMonth to = parseMonthFilter(toMonth);
        boolean invalidMonthRange = from != null && to != null && from.isAfter(to);
        model.addAttribute("pageTitle", "Paper information");
        model.addAttribute("paperFields", paperFormFieldService.allFields());
        model.addAttribute("researchDomains", gov.ssm.auth.service.ResearchDomains.options());
        var pageable = PageRequest.of(Math.max(page, 0), ADMIN_PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"));
        org.springframework.data.domain.Page<PaperInformation> results;
        if (invalidMonthRange) {
            results = new PageImpl<>(List.of(), pageable, 0);
        } else if (from == null && to == null) {
            results = latestPaperPage(findAllMatchingPapers(q.trim()), pageable);
        } else {
            List<PaperInformation> filtered = findAllMatchingPapers(q.trim()).stream()
                    .filter(record -> {
                        YearMonth published = publicationMonth(record);
                        return published != null && (from == null || !published.isBefore(from)) && (to == null || !published.isAfter(to));
                    }).toList();
            filtered = latestPaperRecords(filtered);
            int start = Math.min(Math.toIntExact(pageable.getOffset()), filtered.size());
            int end = Math.min(start + ADMIN_PAGE_SIZE, filtered.size());
            results = new PageImpl<>(filtered.subList(start, end), pageable, filtered.size());
        }
        researchSubmissionService.attachExtras(results.getContent(), "PAPER");
        model.addAttribute("records", results
                .map(record -> toAdminView(record.getId(), submitterUsername(record.getUser()), record.getTitle(), record.getCreatedAt(), mapJson(record.toFieldMap()), "PAPER")));
        model.addAttribute("recordType", "PAPER");
        model.addAttribute("query", q);
        model.addAttribute("fromMonth", fromMonth);
        model.addAttribute("toMonth", toMonth);
        if (invalidMonthRange) {
            model.addAttribute("dateFilterError", "From month/year must be on or before To month/year.");
        }
        return "admin-records";
    }

    @GetMapping("/admin/submissions/new")
    public String newAdminSubmission(@RequestParam(defaultValue = "PAPER") String type, Model model) {
        String normalizedType = "PATENT".equalsIgnoreCase(type) ? "PATENT" : "PAPER";
        model.addAttribute("selectedTopic", normalizedType.toLowerCase(Locale.ROOT));
        model.addAttribute("recordType", normalizedType);
        model.addAttribute("accounts", users.findAll().stream()
                .sorted(java.util.Comparator.comparing(account -> account.getUsername() == null ? "" : account.getUsername(), String.CASE_INSENSITIVE_ORDER))
                .toList());
        model.addAttribute("paperAllFields", paperFormFieldService.allFields());
        model.addAttribute("patentAllFields", patentFormFieldService.allFields());
        model.addAttribute("researchDomains", gov.ssm.auth.service.ResearchDomains.options());
        return "admin-submission";
    }

    @GetMapping("/admin/name-records")
    public String nameRecords(@RequestParam(defaultValue = "") String email, Model model) {
        model.addAttribute("selectedEmail", email);
        model.addAttribute("selectedUser", email.isBlank() ? null : users.findByEmailIgnoreCase(email).orElse(null));
        List<Object> records = new ArrayList<>();
        if (!email.isBlank()) {
            AppUser selected = users.findByEmailIgnoreCase(email).orElse(null);
            if (selected != null) {
                List<PaperInformation> userPapers = papers.findForUser(selected.getId(), selected.getUsername());
                List<PatentInformation> userPatents = patents.findForUser(selected.getId(), selected.getUsername());
                researchSubmissionService.attachExtras(userPapers, "PAPER");
                researchSubmissionService.attachExtras(userPatents, "PATENT");
                records.addAll(userPapers);
                records.addAll(userPatents);
                records.sort((left, right) -> {
                    Instant leftDate = left instanceof PaperInformation paper ? paper.getCreatedAt() : ((PatentInformation) left).getCreatedAt();
                    Instant rightDate = right instanceof PaperInformation paper ? paper.getCreatedAt() : ((PatentInformation) right).getCreatedAt();
                    return rightDate.compareTo(leftDate);
                });
            }
        }
        model.addAttribute("records", records);
        model.addAttribute("paperCount", records.stream().filter(PaperInformation.class::isInstance).count());
        model.addAttribute("patentCount", records.stream().filter(PatentInformation.class::isInstance).count());
        return "admin-name-records";
    }

    @GetMapping("/admin/year-records")
    public String yearRecords(@RequestParam(defaultValue = "0") int year, Model model) {
        int selectedYear = validYear(year) ? year : 0;
        List<PaperInformation> yearPapers = papers.findAllByOrderByCreatedAtDesc().stream()
                .filter(record -> isMeaningfulPaperTitle(record.getTitle()))
                .filter(record -> selectedYear == 0 || java.util.Objects.equals(record.getPublicationYear(), selectedYear))
                .toList();
        List<PatentInformation> yearPatents = patents.findAllByOrderByCreatedAtDesc().stream()
                .filter(record -> isMeaningfulPaperTitle(record.getTitle()))
                .filter(record -> selectedYear == 0 || (record.getFiledDate() != null && record.getFiledDate().startsWith(Integer.toString(selectedYear))))
                .toList();
        researchSubmissionService.attachExtras(yearPapers, "PAPER");
        researchSubmissionService.attachExtras(yearPatents, "PATENT");
        List<Map<String, String>> rows = yearRecordRows(yearPapers, yearPatents);
        model.addAttribute("selectedYear", selectedYear);
        model.addAttribute("years", yearRecordYears());
        model.addAttribute("records", rows);
        model.addAttribute("paperCount", yearPapers.size());
        model.addAttribute("patentCount", yearPatents.size());
        return "admin-year-records";
    }

    @GetMapping("/admin/year-records/pdf")
    public ResponseEntity<byte[]> downloadYearRecordsPdf(@RequestParam(defaultValue = "0") int year,
            @RequestParam(defaultValue = "serial,submitter,count,details,firstAuthor,otherAuthor") String columns) {
        int selectedYear = validYear(year) ? year : 0;
        List<PaperInformation> yearPapers = papers.findAllByOrderByCreatedAtDesc().stream()
                .filter(record -> isMeaningfulPaperTitle(record.getTitle()))
                .filter(record -> selectedYear == 0 || java.util.Objects.equals(record.getPublicationYear(), selectedYear)).toList();
        List<PatentInformation> yearPatents = patents.findAllByOrderByCreatedAtDesc().stream()
                .filter(record -> isMeaningfulPaperTitle(record.getTitle()))
                .filter(record -> selectedYear == 0 || (record.getFiledDate() != null && record.getFiledDate().startsWith(Integer.toString(selectedYear)))).toList();
        researchSubmissionService.attachExtras(yearPapers, "PAPER");
        researchSubmissionService.attachExtras(yearPatents, "PATENT");
        List<Map<String, String>> rows = yearRecordRows(yearPapers, yearPatents);
        List<gov.ssm.auth.util.SubmissionPdfGenerator.YearRecordRow> pdfRows = new ArrayList<>();
        int serial = 1;
        for (Map<String, String> row : rows) pdfRows.add(new gov.ssm.auth.util.SubmissionPdfGenerator.YearRecordRow(
                serial++, row.get("name"), "paper: " + row.get("paperCount") + ", patent: " + row.get("patentCount"), row.get("details"), row.get("firstAuthor"), row.get("otherAuthor")));
        Set<String> selectedColumns = java.util.Arrays.stream(columns.split(","))
                .map(String::trim).filter(Set.of("serial", "submitter", "count", "details", "firstAuthor", "otherAuthor")::contains)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        if (selectedColumns.isEmpty()) selectedColumns.addAll(List.of("serial", "submitter", "count", "details", "firstAuthor", "otherAuthor"));
        byte[] pdf = gov.ssm.auth.util.SubmissionPdfGenerator.generateYearRecords(selectedYear, yearPapers.size(), yearPatents.size(), pdfRows, selectedColumns);
        String label = selectedYear == 0 ? "all_years" : Integer.toString(selectedYear);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"year_records_" + label + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF).body(pdf);
    }

    private List<Integer> yearRecordYears() {
        Set<Integer> result = new LinkedHashSet<>(papers.findSubmissionYears());
        result.addAll(patents.findSubmissionYears());
        return result.stream().filter(this::validYear).sorted(java.util.Comparator.reverseOrder()).toList();
    }

    private List<Map<String, String>> yearRecordRows(List<PaperInformation> yearPapers, List<PatentInformation> yearPatents) {
        Map<String, Map<String, String>> rowsBySubmitter = new LinkedHashMap<>();
        for (PaperInformation paper : yearPapers) {
            Map<String, String> row = rowsBySubmitter.computeIfAbsent(submitterKey(paper.getUserEmail(), paper.getSubmittedByName()),
                    key -> newYearRecordRow(paper.getSubmittedByName()));
            appendYearRecordDetails(row, "PAPER", paper.getId(), java.util.stream.Stream.concat(
                        java.util.stream.Stream.of(Map.entry("Paper name", paper.getTitle())),
                        paper.toFieldMap().entrySet().stream())
                        .map(entry -> entry.getKey() + ": " + entry.getValue())
                        .collect(java.util.stream.Collectors.joining("\n")), "paper");
            appendYearRecordAuthors(row, paper.getFirstAuthor(), paper.getOtherAuthor());
        }
        for (PatentInformation patent : yearPatents) {
            Map<String, String> row = rowsBySubmitter.computeIfAbsent(submitterKey(patent.getMailId(), patent.getSubmittedByName()),
                    key -> newYearRecordRow(patent.getSubmittedByName()));
            appendYearRecordDetails(row, "PATENT", patent.getId(), java.util.stream.Stream.concat(
                        java.util.stream.Stream.of(Map.entry("Patent name", patent.getTitle())),
                        patent.toFieldMap().entrySet().stream())
                        .map(entry -> entry.getKey() + ": " + entry.getValue())
                        .collect(java.util.stream.Collectors.joining("\n")), "patent");
            List<String> inventors = patent.getInventor() == null ? List.of() : java.util.Arrays.stream(patent.getInventor().split("[,;\\n]+" )).map(String::trim).filter(value -> !value.isBlank()).toList();
            appendYearRecordAuthors(row, inventors.isEmpty() ? "" : inventors.get(0), inventors.size() < 2 ? "" : String.join(", ", inventors.subList(1, inventors.size())));
        }
        return new ArrayList<>(rowsBySubmitter.values());
    }

    private String submitterKey(String email, String name) {
        return email == null || email.isBlank() ? "name:" + (name == null ? "" : name.trim().toLowerCase(Locale.ROOT)) : email.trim().toLowerCase(Locale.ROOT);
    }

    private Map<String, String> newYearRecordRow(String submitterName) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("name", submitterName == null || submitterName.isBlank() ? "Unknown submitter" : submitterName);
        row.put("paperCount", "0");
        row.put("patentCount", "0");
        row.put("count", "paper: 0, patent: 0");
        row.put("details", "");
        row.put("recordActions", "");
        row.put("firstAuthor", "");
        row.put("otherAuthor", "");
        return row;
    }

    private void appendYearRecordDetails(Map<String, String> row, String recordType, Long recordId, String details, String type) {
        String countKey = type + "Count";
        int itemNumber = Integer.parseInt(row.get(countKey)) + 1;
        row.put(countKey, Integer.toString(itemNumber));
        row.put("count", "paper: " + row.get("paperCount") + ", patent: " + row.get("patentCount"));
        String heading = type.equals("paper") ? itemNumber + ". Paper details" : itemNumber + ". Patent details";
        String block = heading + "\n" + details;
        row.put("details", row.get("details").isBlank() ? block : row.get("details") + "|||" + block);
        String action = recordType + ":" + recordId;
        row.put("recordActions", row.get("recordActions").isBlank() ? action : row.get("recordActions") + "|||" + action);
    }

    private void appendYearRecordAuthors(Map<String, String> row, String firstAuthor, String otherAuthors) {
        appendUniqueNames(row, "firstAuthor", firstAuthor);
        appendUniqueNames(row, "otherAuthor", otherAuthors);
    }

    private void appendUniqueNames(Map<String, String> row, String key, String names) {
        if (names == null || names.isBlank()) return;
        List<String> collected = new ArrayList<>();
        if (!row.get(key).isBlank()) collected.addAll(java.util.Arrays.asList(row.get(key).split("; ")));
        for (String name : names.split("[,;\\n]+")) {
            String cleaned = name.trim();
            if (!cleaned.isBlank() && collected.stream().noneMatch(existing -> existing.equalsIgnoreCase(cleaned))) collected.add(cleaned);
        }
        row.put(key, String.join("; ", collected));
    }

    @GetMapping("/admin/api/name-records/users")
    @ResponseBody
    public List<gov.ssm.auth.dto.AuthorSuggestion> searchNameRecordsUsers(@RequestParam(defaultValue = "") String q) {
        String query = q.trim();
        if (query.length() < 1) return List.of();
        return users.findAuthorNameSuggestions(query, PageRequest.of(0, 20)).stream()
                .map(account -> new gov.ssm.auth.dto.AuthorSuggestion(account.getUsername() == null || account.getUsername().isBlank()
                        ? account.getEmail() : account.getUsername(), account.getEmail()))
                .toList();
    }

    @GetMapping("/admin/name-records/records/{type}/{id}/pdf")
    public ResponseEntity<byte[]> downloadUserRecordPdf(@PathVariable String type, @PathVariable Long id) {
        String normalizedType = type.toUpperCase(Locale.ROOT);
        String title;
        String submittedBy;
        Instant createdAt;
        Map<String, String> fields;
        if ("PAPER".equals(normalizedType)) {
            PaperInformation paper = papers.findById(id).orElse(null);
            if (paper == null) return ResponseEntity.notFound().build();
            researchSubmissionService.attachExtras(List.of(paper), "PAPER");
            title = paper.getTitle(); submittedBy = paper.getUserEmail(); createdAt = paper.getCreatedAt(); fields = paper.toFieldMap();
        } else if ("PATENT".equals(normalizedType)) {
            PatentInformation patent = patents.findById(id).orElse(null);
            if (patent == null) return ResponseEntity.notFound().build();
            researchSubmissionService.attachExtras(List.of(patent), "PATENT");
            title = patent.getTitle(); submittedBy = patent.getUserEmail(); createdAt = patent.getCreatedAt(); fields = patent.toFieldMap();
        } else return ResponseEntity.notFound().build();
        String date = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault()).format(createdAt);
        byte[] pdf = gov.ssm.auth.util.SubmissionPdfGenerator.generate(title, normalizedType, submittedBy, date, fields);
        String safeTitle = title == null ? "submission" : title.replaceAll("[^A-Za-z0-9._-]+", "_");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + normalizedType.toLowerCase(Locale.ROOT) + "_" + safeTitle + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF).body(pdf);
    }

    @GetMapping("/admin/name-records/{email}/pdf")
    public ResponseEntity<byte[]> downloadAllUserRecordsPdf(@PathVariable String email) {
        AppUser selected = users.findByEmailIgnoreCase(email).orElse(null);
        if (selected == null) return ResponseEntity.notFound().build();
        List<PaperInformation> userPapers = papers.findForUser(selected.getId(), selected.getUsername());
        List<PatentInformation> userPatents = patents.findForUser(selected.getId(), selected.getUsername());
        researchSubmissionService.attachExtras(userPapers, "PAPER");
        researchSubmissionService.attachExtras(userPatents, "PATENT");
        List<gov.ssm.auth.util.SubmissionPdfGenerator.ReportRow> reportRows = new ArrayList<>();
        List<Object> records = new ArrayList<>();
        records.addAll(userPapers);
        records.addAll(userPatents);
        records.sort((left, right) -> {
            Instant leftDate = left instanceof PaperInformation paper ? paper.getCreatedAt() : ((PatentInformation) left).getCreatedAt();
            Instant rightDate = right instanceof PaperInformation paper ? paper.getCreatedAt() : ((PatentInformation) right).getCreatedAt();
            return rightDate.compareTo(leftDate);
        });
        int serial = 1;
        for (Object record : records) {
            if (record instanceof PaperInformation paper) {
                String details = paper.toFieldMap().entrySet().stream().map(entry -> entry.getKey() + ": " + entry.getValue())
                        .collect(java.util.stream.Collectors.joining("; "));
                reportRows.add(new gov.ssm.auth.util.SubmissionPdfGenerator.ReportRow(serial++, "PAPER", paper.getTitle(),
                        paper.getFirstAuthor(), paper.getOtherAuthor(), DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
                                .withZone(ZoneId.systemDefault()).format(paper.getCreatedAt()), details));
            } else {
                PatentInformation patent = (PatentInformation) record;
                String details = patent.toFieldMap().entrySet().stream().map(entry -> entry.getKey() + ": " + entry.getValue())
                        .collect(java.util.stream.Collectors.joining("; "));
                reportRows.add(new gov.ssm.auth.util.SubmissionPdfGenerator.ReportRow(serial++, "PATENT", patent.getTitle(),
                        patent.getInventor(), "—", DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
                                .withZone(ZoneId.systemDefault()).format(patent.getCreatedAt()), details));
            }
        }
        byte[] pdf = gov.ssm.auth.util.SubmissionPdfGenerator.generateTabularReport(
                selected.getUsername() == null ? selected.getEmail() : selected.getUsername(), selected.getEmail(),
                userPapers.size(), userPatents.size(), reportRows);
        String safeName = (selected.getUsername() == null ? selected.getEmail() : selected.getUsername()).replaceAll("[^A-Za-z0-9._-]+", "_");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + safeName + "_all_records_A4_portrait.pdf\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.APPLICATION_PDF).body(pdf);
    }

    @GetMapping("/admin/api/author-suggestions")
    @ResponseBody
    public List<gov.ssm.auth.dto.AuthorSuggestion> adminAuthorSuggestions(
            @RequestParam(defaultValue = "") String q, @AuthenticationPrincipal UserDetails admin) {
        return researchSubmissionService.suggestAuthors(admin == null ? "" : admin.getUsername(), q);
    }

    @PostMapping("/admin/submissions/create")
    public String createSubmissionForUser(@RequestParam String targetEmail, @RequestParam String type,
            @RequestParam org.springframework.util.MultiValueMap<String, String> params,
            RedirectAttributes redirectAttributes) {
        String normalizedType = "PATENT".equalsIgnoreCase(type) ? "PATENT" : "PAPER";
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        fields.put("title", params.getFirst("title"));
        if ("PAPER".equals(normalizedType)) {
            for (var field : paperFormFieldService.activeFields()) fields.put(field.getFieldKey(), params.getFirst(field.getFieldKey()));
            List<String> domains = params.get("researchDomains");
            fields.put(gov.ssm.auth.service.ResearchDomains.FIELD_KEY, domains == null ? "" : String.join(", ", domains));
            fields.put(gov.ssm.auth.service.ResearchDomains.OTHER_FIELD_KEY, params.getFirst(gov.ssm.auth.service.ResearchDomains.OTHER_FIELD_KEY));
        } else {
            for (String key : List.of("patentId", "patentNumber", "inventor", "filedDate", "patentFilingCountry", "status"))
                fields.put(key, params.getFirst(key));
            for (var field : patentFormFieldService.activeFields()) {
                if (!(field.getLabel() + " " + field.getFieldKey()).toLowerCase(Locale.ROOT).contains("status"))
                    fields.put(field.getFieldKey(), params.getFirst(field.getFieldKey()));
            }
        }
        try {
            researchSubmissionService.create(targetEmail, normalizedType, fields);
            redirectAttributes.addFlashAttribute("adminSubmissionSuccess", normalizedType + " submission saved for " + targetEmail + ".");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("adminSubmissionError", exception.getMessage());
        }
        return "redirect:/admin/submissions/new?type=" + normalizedType;
    }

    @PostMapping("/admin/papers/fields")
    public String addPaperField(@RequestParam String label, @RequestParam String inputType,
            @RequestParam(defaultValue = "") String options,
            @RequestParam(defaultValue = "false") boolean required,
            @RequestParam(defaultValue = "0") int displayOrder, RedirectAttributes redirectAttributes) {
        try {
            paperFormFieldService.add(label, inputType, options, required, displayOrder);
            redirectAttributes.addFlashAttribute("fieldSuccess", "The paper field was added to the user form.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/papers";
    }

    @PostMapping("/admin/papers/research-domains")
    public String addResearchDomain(@RequestParam String label, RedirectAttributes redirectAttributes) {
        try {
            gov.ssm.auth.service.ResearchDomains.add(label);
            redirectAttributes.addFlashAttribute("fieldSuccess", "Research domain added to the user form.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/papers";
    }

    @PostMapping("/admin/papers/research-domains/delete")
    public String deleteResearchDomain(@RequestParam String label, RedirectAttributes redirectAttributes) {
        try {
            gov.ssm.auth.service.ResearchDomains.remove(label);
            redirectAttributes.addFlashAttribute("fieldSuccess", "Research domain removed from the user form.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/papers";
    }

    @PostMapping("/admin/papers/fields/{id}/edit")
    public String editPaperField(@PathVariable long id, @RequestParam String label, @RequestParam String inputType,
            @RequestParam(defaultValue = "") String options,
            @RequestParam(defaultValue = "false") boolean required,
            @RequestParam(defaultValue = "0") int displayOrder, RedirectAttributes redirectAttributes) {
        try {
            paperFormFieldService.update(id, label, inputType, options, required, displayOrder);
            redirectAttributes.addFlashAttribute("fieldSuccess", "The paper field was updated.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/papers";
    }

    @PostMapping("/admin/papers/fields/{id}/delete")
    public String deletePaperField(@PathVariable long id, RedirectAttributes redirectAttributes) {
        try {
            paperFormFieldService.remove(id);
            redirectAttributes.addFlashAttribute("fieldSuccess", "The paper field was removed from the user form.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/papers";
    }

    @PostMapping("/admin/papers/fields/{id}/active")
    public String setPaperFieldActive(@PathVariable long id, @RequestParam boolean active, RedirectAttributes redirectAttributes) {
        try { paperFormFieldService.setActive(id, active); redirectAttributes.addFlashAttribute("fieldSuccess", "Paper field status updated."); }
        catch (IllegalArgumentException exception) { redirectAttributes.addFlashAttribute("fieldError", exception.getMessage()); }
        return "redirect:/admin/papers";
    }

    @GetMapping("/admin/patents")
    public String patents(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int year, @RequestParam(defaultValue = "0") int month,
            @RequestParam(defaultValue = "0") int page, Model model) {
        int selectedYear = validYear(year) ? year : 0;
        int selectedMonth = selectedYear > 0 && month >= 1 && month <= 12 ? month : 0;
        Instant[] range = dateRange(selectedYear, selectedMonth);
        model.addAttribute("pageTitle", "Patent information");
        model.addAttribute("patentFields", patentFormFieldService.allFields());
        var pageable = PageRequest.of(Math.max(page, 0), ADMIN_PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"));
        var results = selectedYear == 0 ? patents.searchAdmin(q.trim(), pageable) : patents.searchAdmin(q.trim(), range[0], range[1], pageable);
        researchSubmissionService.attachExtras(results.getContent(), "PATENT");
        model.addAttribute("records", results
                .map(record -> toAdminView(record.getId(), submitterUsername(record.getUser()), record.getTitle(), record.getCreatedAt(), mapJson(record.toFieldMap()), "PATENT")));
        model.addAttribute("recordType", "PATENT");
        model.addAttribute("query", q);
        model.addAttribute("years", years(patents.findSubmissionYears()));
        model.addAttribute("selectedYear", selectedYear);
        model.addAttribute("selectedMonth", selectedMonth);
        return "admin-records";
    }

    @PostMapping("/admin/submissions/{type}/{id}/delete")
    public String deleteSubmission(@PathVariable String type, @PathVariable Long id,
            RedirectAttributes redirectAttributes) {
        boolean deleted = researchSubmissionService.deleteAny(type, id);
        redirectAttributes.addFlashAttribute(deleted ? "submissionSuccess" : "submissionError",
                deleted ? "The submission was deleted." : "That submission was not found.");
        return "redirect:" + ("PATENT".equalsIgnoreCase(type) ? "/admin/patents" : "/admin/papers");
    }

    @PostMapping("/admin/year-records/submissions/{type}/{id}/delete")
    public String deleteYearRecordSubmission(@PathVariable String type, @PathVariable Long id,
            @RequestParam(defaultValue = "0") int year, RedirectAttributes redirectAttributes) {
        boolean deleted = researchSubmissionService.deleteAny(type, id);
        redirectAttributes.addFlashAttribute(deleted ? "submissionSuccess" : "submissionError",
                deleted ? "The submission was deleted." : "That submission was not found.");
        return "redirect:/admin/year-records?year=" + (validYear(year) ? year : 0);
    }

    private boolean validYear(int year) {
        return year >= 2000 && year <= java.time.Year.now().getValue() + 1;
    }

    private Instant[] dateRange(int year, int month) {
        if (year == 0) return new Instant[] {null, null};
        LocalDate start = LocalDate.of(year, month == 0 ? 1 : month, 1);
        LocalDate end = month == 0 ? start.plusYears(1) : start.plusMonths(1);
        ZoneId zone = ZoneId.systemDefault();
        return new Instant[] {start.atStartOfDay(zone).toInstant(), end.atStartOfDay(zone).toInstant()};
    }

    private List<Integer> years(List<Integer> availableYears) {
        Set<Integer> values = new LinkedHashSet<>(availableYears);
        values.add(java.time.Year.now().getValue());
        return values.stream().sorted(java.util.Comparator.reverseOrder()).toList();
    }

    @PostMapping("/admin/patents/fields")
    public String addPatentField(@RequestParam String label, @RequestParam String inputType,
            @RequestParam(defaultValue = "") String options, @RequestParam(defaultValue = "false") boolean required,
            RedirectAttributes redirectAttributes) {
        try {
            patentFormFieldService.add(label, inputType, options, required);
            redirectAttributes.addFlashAttribute("fieldSuccess", "The patent field was added to the user form.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/patents";
    }

    @PostMapping("/admin/patents/fields/{id}/delete")
    public String deletePatentField(@PathVariable long id, RedirectAttributes redirectAttributes) {
        try {
            patentFormFieldService.remove(id);
            redirectAttributes.addFlashAttribute("fieldSuccess", "The patent field was removed from the user form.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("fieldError", exception.getMessage());
        }
        return "redirect:/admin/patents";
    }

    @PostMapping("/admin/patents/fields/{id}/active")
    public String setPatentFieldActive(@PathVariable long id, @RequestParam boolean active, RedirectAttributes redirectAttributes) {
        try { patentFormFieldService.setActive(id, active); redirectAttributes.addFlashAttribute("fieldSuccess", "Patent field status updated."); }
        catch (IllegalArgumentException exception) { redirectAttributes.addFlashAttribute("fieldError", exception.getMessage()); }
        return "redirect:/admin/patents";
    }

    @GetMapping("/admin/users")
    public String users(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("users", users.findByEmailContainingIgnoreCase(q.trim(), PageRequest.of(Math.max(page, 0), ADMIN_PAGE_SIZE, Sort.by(Sort.Direction.ASC, "email"))));
        model.addAttribute("query", q);
        return "admin-users";
    }

    @GetMapping("/admin/users/create")
    public String createUserPage(Model model) {
        if (!model.containsAttribute("form")) model.addAttribute("form", new RegistrationForm());
        return "admin-user-create";
    }

    @PostMapping("/admin/users/create")
    public String createUser(@Valid @ModelAttribute("form") RegistrationForm form,
            BindingResult bindingResult, RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) return "admin-user-create";
        try {
            registrationService.register(form);
            redirectAttributes.addFlashAttribute("createdUserEmail", form.getEmail().trim().toLowerCase(Locale.ROOT));
            return "redirect:/admin/users";
        } catch (EmailAlreadyRegisteredException exception) {
            bindingResult.rejectValue("email", "duplicate", exception.getMessage());
            return "admin-user-create";
        }
    }

    @PostMapping("/admin/users/import")
    public String importUserAccounts(@RequestParam("file") MultipartFile file, RedirectAttributes redirectAttributes) {
        try {
            if (file.isEmpty()) throw new IllegalArgumentException("Choose an .xlsx file containing a User Email column.");
            String filename = file.getOriginalFilename();
            if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                throw new IllegalArgumentException("Upload an .xlsx Excel workbook.");
            }
            RegistrationService.BulkAccountResult result = registrationService.importAccounts(file.getBytes());
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("totalRows", result.totalRows());
            summary.put("createdCount", result.createdCount());
            summary.put("skippedCount", result.skippedCount());
            summary.put("skippedRows", result.skippedRows().stream().map(row -> Map.of("rowNumber", row.rowNumber(), "reason", row.reason())).toList());
            redirectAttributes.addFlashAttribute("accountImportSummary", summary);
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("accountImportError", exception.getMessage());
        } catch (java.io.IOException exception) {
            redirectAttributes.addFlashAttribute("accountImportError", "Could not read the selected Excel workbook.");
        } catch (RuntimeException exception) {
            String message = exception.getMessage();
            redirectAttributes.addFlashAttribute("accountImportError", message == null || message.isBlank()
                    ? "The account import could not be saved. Check the workbook and try again."
                    : message);
        }
        return "redirect:/admin/users/create";
    }

    @GetMapping("/admin/users/template")
    public ResponseEntity<byte[]> downloadAccountTemplate() {
        byte[] workbook = ExcelWorkbookWriter.create(List.of("User Email", "Paper ID", "Patent ID", "Emp ID", "Username", "Team"), List.of());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=user-credential-template.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(workbook);
    }

    private String mapJson(Map<String, String> fields) { try { return objectMapper.writeValueAsString(fields); } catch (Exception ignored) { return "{}"; } }

    private String submitterUsername(AppUser user) {
        if (user == null || user.getUsername() == null || user.getUsername().isBlank()) return "Not linked";
        return user.getUsername().trim();
    }

    private AdminRecordView toAdminView(Long id, String username, String title, Instant createdAt, String detailsJson, String type) {
        Map<String, String> fields = parseRecordFields(detailsJson, type);
        String fieldsJson;
        try {
            fieldsJson = objectMapper.writeValueAsString(fields);
        } catch (Exception ignored) {
            fieldsJson = "{}";
        }
        return new AdminRecordView(id, username, title, createdAt, fields, fieldsJson);
    }

    private Map<String, String> parseRecordFields(String detailsJson, String type) {
        Map<String, String> submittedFields = parseDetails(detailsJson);
        Map<String, String> labels = fieldLabels(type);
        Map<String, String> fields = new LinkedHashMap<>();
        Set<String> visibleLabels = new LinkedHashSet<>();
        submittedFields.forEach((key, value) -> {
            if (!"title".equals(key)) {
                String label = labels.getOrDefault(key, readableLabel(key));
                String normalizedLabel = canonicalRecordLabel(label);
                String normalizedValue = value == null ? "" : value.trim().replaceAll("\\s+", " ");
                if (visibleLabels.add(normalizedLabel)) fields.put(label, normalizedValue);
            }
        });
        return fields;
    }

    private String canonicalRecordLabel(String label) {
        String normalized = normalizeDetailKey(label);
        return switch (normalized) {
            case "patenttitle", "title" -> "patenttitle";
            case "patentnumber" -> "patentnumber";
            case "inventor", "inventors" -> "inventors";
            case "fileddate" -> "fileddate";
            case "patentfilingcountry", "country" -> "patentfilingcountry";
            case "status" -> "status";
            case "papername", "venue", "conferencename", "journalname" -> "papername";
            case "publication", "publicationname" -> "publicationname";
            case "publicationyear", "publicationmonth", "publicationmonthandyear", "monthyearconference" -> "publicationperiod";
            case "firstauthor" -> "firstauthor";
            case "otherauthor", "otherauthors" -> "otherauthors";
            case "paperbelongstodomains", "researchdomains" -> "researchdomains";
            case "papertitle" -> "papertitle";
            default -> normalized;
        };
    }

    private Map<String, String> fieldLabels(String type) {
        Map<String, String> labels = new LinkedHashMap<>();
        if ("PAPER".equals(type)) {
            paperFormFieldService.allFields().forEach(field -> labels.put(field.getFieldKey(), field.getLabel()));
        } else {
            patentFormFieldService.allFields().forEach(field -> labels.put(field.getFieldKey(), field.getLabel()));
        }
        return labels;
    }

    private String readableLabel(String key) {
        return key.replaceAll("([a-z0-9])([A-Z])", "$1 $2")
                .replace('_', ' ').replace('-', ' ').replaceAll("\\s+", " ").trim();
    }

}
