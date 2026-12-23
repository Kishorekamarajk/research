package gov.ssm.auth.dao;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "patent_information")
public class PatentInformation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") private AppUser user;
    @Column(name = "patent_id", length = 255) private String patentId;
    @Column(name = "patent_title", columnDefinition = "text") private String patentTitle;
    @Column(name = "patent_number", length = 255) private String patentNumber;
    @Column(name = "inventor", columnDefinition = "text") private String inventor;
    @Column(name = "filed_date") private java.time.LocalDate filedDate;
    @Column(name = "patent_filing_country", length = 255) private String patentFilingCountry;
    @Column(name = "status", length = 255) private String status;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Transient private boolean importedByAdmin;
    @Transient private boolean sharedWithCurrentUser;
    @Transient private boolean editableByCurrentUser;
    @Transient private String importedMailId;
    @Transient private String submittedByName;
    @Transient private java.util.Map<String, String> dynamicFields = new java.util.LinkedHashMap<>();
    @Transient private java.util.Map<String, String> pendingExtras = new java.util.LinkedHashMap<>();

    protected PatentInformation() {}
    public PatentInformation(AppUser user, String title, String detailsJson) { this(user, user == null ? null : user.getEmail(), title, detailsJson, false); }
    public PatentInformation(AppUser user, String mailId, String title, String detailsJson, boolean importedByAdmin) {
        this.user=user; this.patentTitle=title; this.createdAt=Instant.now(); this.importedByAdmin=importedByAdmin; this.importedMailId=mailId;
    }
    public void applyFields(java.util.Map<String, String> fields) {
        this.patentId = fields.get("patentId");
        this.patentTitle = fields.getOrDefault("patentTitle", fields.getOrDefault("patent_title", fields.getOrDefault("title", patentTitle)));
        this.patentNumber = fields.getOrDefault("patentNumber", fields.get("patent_number"));
        this.inventor = fields.getOrDefault("inventor", fields.getOrDefault("inventors", fields.get("inventor")));
        this.filedDate = parseDate(fields.getOrDefault("filedDate", fields.get("filed_date")));
        this.patentFilingCountry = fields.getOrDefault("patentFilingCountry", fields.getOrDefault("patent_filing_country", fields.get("country")));
        this.status = fields.get("status");
        java.util.Set<String> fixed = java.util.Set.of("title", "patentTitle", "patent_title", "patentId", "patent_id", "patentNumber", "patent_number", "inventor", "inventors", "filedDate", "filed_date", "country", "patentFilingCountry", "patent_filing_country", "status");
        fields.forEach((key, value) -> { if (!fixed.contains(key)) pendingExtras.put(key, value); });
    }
    public java.util.Map<String, String> toFieldMap() {
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        values.put("Patent ID", patentId); values.put("Patent title", patentTitle); values.put("Patent Number", patentNumber);
        values.put("Inventor", inventor); values.put("Filed Date", getFiledDate());
        values.put("Patent Filing country", patentFilingCountry); values.put("Status", status);
        dynamicFields.forEach(values::put); pendingExtras.forEach(values::put); values.values().removeIf(java.util.Objects::isNull); return values;
    }
    private java.time.LocalDate parseDate(String value) { if(value == null || value.isBlank()) return null; try { return java.time.LocalDate.parse(value); } catch(java.time.format.DateTimeParseException ignored) { return null; } }
    public Long getId(){return id;} public AppUser getUser(){return user;} public Long getUserId(){return user == null ? null : user.getId();}
    public String getUserEmail(){return user == null ? importedMailId : user.getEmail();}
    public String getSubmittedByName(){return submittedByName == null || submittedByName.isBlank() ? importedMailId : submittedByName;}
    public void setSubmittedByName(String submittedByName){this.submittedByName=submittedByName;}
    public String getUpdatedBy(){return getSubmittedByName();}
    public boolean isSharedWithCurrentUser(){return sharedWithCurrentUser;}
    public void setSharedWithCurrentUser(boolean shared){this.sharedWithCurrentUser=shared;}
    public boolean isEditableByCurrentUser(){return editableByCurrentUser;}
    public void setEditableByCurrentUser(boolean editable){this.editableByCurrentUser=editable;}
    public void assignUser(AppUser user) { this.user = user; if (user != null) this.importedMailId = user.getEmail(); }
    public String getMailId(){return user == null ? importedMailId : user.getEmail();} public String getPatentId(){return patentId;}
    public String getPatentTitle(){return patentTitle;} public String getPatentNumber(){return patentNumber;} public String getInventor(){return inventor;}
    public String getFiledDate(){return filedDate == null ? null : filedDate.toString();} public String getPatentFilingCountry(){return patentFilingCountry;} public String getStatus(){return status;}
    public String getTitle(){return patentTitle;} public String getDetailsJson(){ try { var values = new java.util.LinkedHashMap<String, String>(dynamicFields); values.putAll(toFieldMap()); values.put("title", patentTitle); values.put("patentTitle", patentTitle); values.put("patentNumber", patentNumber); values.put("inventors", inventor); values.put("filedDate", getFiledDate()); values.put("country", patentFilingCountry); values.put("status", status); return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(values); } catch (Exception ignored) { return "{}"; } }
    public void setDynamicFields(java.util.Map<String, String> values) { this.dynamicFields = new java.util.LinkedHashMap<>(values); }
    public java.util.Map<String, String> getPendingExtras() { return pendingExtras; }
    public Instant getCreatedAt(){return createdAt;}
    public String getType(){return "PATENT";} public boolean isImportedByAdmin(){return importedByAdmin;}
    @PrePersist void onCreate() { if (createdAt == null) createdAt=Instant.now(); }
}
