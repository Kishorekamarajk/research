package gov.ssm.auth.dao;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "paper_information")
public class PaperInformation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") private AppUser user;
    @Column(name = "paper_id", length = 255) private String paperId;
    @Column(name = "paper_title", columnDefinition = "text") private String paperTitle;
    @Column(name = "paper_belongs_to_domains", columnDefinition = "text") private String paperBelongsToDomains;
    @Column(name = "paper_name", columnDefinition = "text") private String paperName;
    @Column(name = "publication_name", columnDefinition = "text") private String publicationName;
    @Column(name = "category", length = 255) private String category;
    @Column(name = "publication_year") private Integer publicationYear;
    @Column(name = "publication_month") private Integer publicationMonth;
    @Column(name = "first_author", columnDefinition = "text") private String firstAuthor;
    @Column(name = "other_author", columnDefinition = "text") private String otherAuthor;
    @Column(name = "mail_id", length = 254) private String mailId;
    @Column(name = "updated_by", length = 255) private String updatedBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Transient private boolean importedByAdmin;
    @Transient private boolean sharedWithCurrentUser;
    @Transient private boolean editableByCurrentUser;
    @Transient private String legacyDetailsJson;
    @Transient private String submittedByName;
    @Transient private java.util.Map<String, String> dynamicFields = new java.util.LinkedHashMap<>();
    @Transient private java.util.Map<String, String> pendingExtras = new java.util.LinkedHashMap<>();

    protected PaperInformation() {}

    public PaperInformation(AppUser user, String paperTitle, String detailsJson) {
        this(user, user == null ? null : user.getEmail(), paperTitle, detailsJson, false);
    }

    public PaperInformation(AppUser user, String mailId, String paperTitle, String detailsJson, boolean importedByAdmin) {
        this.user = user;
        this.mailId = mailId;
        this.paperTitle = paperTitle;
        this.createdAt = Instant.now();
        this.importedByAdmin = importedByAdmin;
        this.legacyDetailsJson = detailsJson;
    }

    public void applyFields(java.util.Map<String, String> fields) {
        this.mailId = user == null ? mailId : user.getEmail();
        this.paperId = fields.get("paperId");
        this.paperTitle = first(fields, "paperTitle", "paper_title", "title");
        this.paperBelongsToDomains = first(fields, "paperBelongsToDomains", "researchDomains");
        this.paperName = first(fields, "paperName", "paper_name", "venue");
        this.publicationName = first(fields, "publicationName", "publication_name", "publication");
        this.category = fields.get("category");
        String publicationValue = first(fields, "publicationMonth", "publication_month", "publicationMonthAndYear", "publicationYear", "publication_year");
        if (publicationValue == null || publicationValue.isBlank()) {
            publicationValue = fields.entrySet().stream()
                    .filter(entry -> entry.getKey().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "").matches(".*(publicationmonthandyear|publicationmonth|monthyear).*"))
                    .map(java.util.Map.Entry::getValue).filter(value -> value != null && !value.isBlank()).findFirst().orElse(null);
        }
        this.publicationYear = year(publicationValue);
        this.publicationMonth = month(publicationValue);
        this.firstAuthor = first(fields, "firstAuthor", "first_author");
        this.otherAuthor = first(fields, "otherAuthor", "other_author", "otherAuthors");
        java.util.Set<String> fixed = java.util.Set.of("title", "paperTitle", "paper_title", "paperId", "paper_id", "researchDomains", "researchDomainOther", "paperBelongsToDomains", "paper_belongs_to_domains", "paperName", "paper_name", "venue", "publicationName", "publication_name", "publication", "category", "publicationYear", "publication_year", "publicationMonth", "firstAuthor", "first_author", "otherAuthor", "other_author", "otherAuthors");
        fields.forEach((key, value) -> { if (!fixed.contains(key)) pendingExtras.put(key, value); });
    }

    public void applyExistingSubmissionFields(java.util.Map<String, String> fields) {
        String savedFirstAuthor = firstAuthor;
        String savedOtherAuthors = otherAuthor;
        applyFields(fields);
        firstAuthor = savedFirstAuthor;
        if (savedOtherAuthors != null) {
            java.util.Arrays.stream(savedOtherAuthors.split("[,;\\n]+"))
                    .map(String::trim).filter(value -> !value.isBlank()).forEach(this::addOtherAuthorIfMissing);
        }
    }

    public java.util.Map<String, String> toFieldMap() {
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        values.put("Paper ID", paperId); values.put("Paper title", paperTitle);
        values.put("Paper Belongs To [domain(s)]", paperBelongsToDomains); values.put("Paper name", paperName);
        values.put("Publication name", publicationName); values.put("Category", category);
        values.put("Publication month and year", getPublicationMonthValue());
        values.put("First author", firstAuthor); values.put("Other author", otherAuthor);
        dynamicFields.forEach(values::put);
        pendingExtras.forEach(values::put);
        values.values().removeIf(java.util.Objects::isNull);
        return values;
    }

    public String getUserEmail() { return mailId != null ? mailId : user == null ? null : user.getEmail(); }
    public String getSubmittedByName() { return submittedByName == null || submittedByName.isBlank() ? getUserEmail() : submittedByName; }
    public void setSubmittedByName(String submittedByName) { this.submittedByName = submittedByName; }
    public String getUpdatedBy() { return updatedBy == null || updatedBy.isBlank() ? getSubmittedByName() : updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public boolean isSharedWithCurrentUser() { return sharedWithCurrentUser; }
    public void setSharedWithCurrentUser(boolean shared) { this.sharedWithCurrentUser = shared; }
    public boolean isEditableByCurrentUser() { return editableByCurrentUser; }
    public void setEditableByCurrentUser(boolean editable) { this.editableByCurrentUser = editable; }
    public void assignUser(AppUser user) { this.user = user; if (user != null) this.mailId = user.getEmail(); }

    public boolean addOtherAuthorIfMissing(String authorName) {
        if (authorName == null || authorName.isBlank() || sameAuthor(firstAuthor, authorName)) return false;
        String existing = otherAuthor == null ? "" : otherAuthor.trim();
        if (!existing.isBlank()) {
            for (String author : existing.split("[,;]")) {
                if (sameAuthor(author, authorName)) return false;
            }
        }
        otherAuthor = existing.isBlank() ? authorName.trim() : existing + ", " + authorName.trim();
        return true;
    }

    private boolean sameAuthor(String left, String right) {
        if (left == null || right == null) return false;
        java.util.List<String> leftParts = java.util.Arrays.stream(left.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{Alnum}]+", " ").trim().split("\\s+"))
                .filter(part -> !part.isBlank()).distinct().sorted().toList();
        java.util.List<String> rightParts = java.util.Arrays.stream(right.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{Alnum}]+", " ").trim().split("\\s+"))
                .filter(part -> !part.isBlank()).distinct().sorted().toList();
        return !leftParts.isEmpty() && leftParts.equals(rightParts);
    }

    private String first(java.util.Map<String, String> fields, String... keys) {
        for (String key : keys) if (fields.containsKey(key)) return fields.get(key);
        return null;
    }

    private Integer year(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        if (normalized.length() >= 4) normalized = normalized.substring(0, 4);
        try { return Integer.valueOf(normalized); } catch (NumberFormatException ignored) { return null; }
    }

    private Integer month(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        java.util.regex.Matcher iso = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{1,2})").matcher(normalized);
        if (iso.find()) {
            int month = Integer.parseInt(iso.group(2));
            return month >= 1 && month <= 12 ? month : null;
        }
        try { return java.time.YearMonth.parse(normalized, java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu", java.util.Locale.ENGLISH)).getMonthValue(); }
        catch (java.time.format.DateTimeParseException ignored) { }
        try { return java.time.YearMonth.parse(normalized, java.time.format.DateTimeFormatter.ofPattern("MMM uuuu", java.util.Locale.ENGLISH)).getMonthValue(); }
        catch (java.time.format.DateTimeParseException ignored) { }
        return null;
    }

    public Long getId(){return id;} public AppUser getUser(){return user;} public Long getUserId(){return user == null ? null : user.getId();}
    public String getMailId(){return mailId;} public String getPaperId(){return paperId;} public String getPaperTitle(){return paperTitle;}
    public String getPaperBelongsToDomains(){return paperBelongsToDomains;} public String getPaperName(){return paperName;}
    public String getPublicationName(){return publicationName;} public String getCategory(){return category;}
    public Integer getPublicationYear(){return publicationYear;} public Integer getPublicationMonth(){return publicationMonth;}
    public String getPublicationMonthValue(){return publicationYear == null ? null : publicationMonth == null ? publicationYear.toString() : String.format(java.util.Locale.ROOT, "%04d-%02d", publicationYear, publicationMonth);}
    public String getFirstAuthor(){return firstAuthor;}
    public String getOtherAuthor(){return otherAuthor;} public String getTitle(){return paperTitle;} public Instant getCreatedAt(){return createdAt;}
    public String getDetailsJson(){ if (dynamicFields.isEmpty() && pendingExtras.isEmpty() && legacyDetailsJson != null && !legacyDetailsJson.isBlank() && !"{}".equals(legacyDetailsJson)) return legacyDetailsJson; try { var values = new java.util.LinkedHashMap<String, String>(dynamicFields); values.putAll(toFieldMap()); values.put("title", paperTitle); values.put("paperTitle", paperTitle); values.put("researchDomains", paperBelongsToDomains); values.put("venue", paperName); values.put("publication", publicationName); values.put("category", category); values.put("publicationYear", publicationYear == null ? "" : publicationYear.toString()); values.put("publicationMonth", getPublicationMonthValue()); values.put("firstAuthor", firstAuthor); values.put("otherAuthors", otherAuthor); return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(values); } catch (Exception ignored) { return "{}"; } }
    public void setDynamicFields(java.util.Map<String, String> values) { this.dynamicFields = new java.util.LinkedHashMap<>(values); }
    public java.util.Map<String, String> getDynamicFields() { return java.util.Collections.unmodifiableMap(dynamicFields); }
    public java.util.Map<String, String> getPendingExtras() { return pendingExtras; }
    public String getType(){return "PAPER";} public boolean isImportedByAdmin(){return importedByAdmin;}
    @PrePersist void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
}
