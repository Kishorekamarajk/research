package gov.ssm.auth.dto;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Read-only view used to render submitted research fields in the admin table. */
public class AdminRecordView {
    private final Long id;
    private final String submitterUsername;
    private final String title;
    private final Instant createdAt;
    private final String createdAtLabel;
    private final String updatedAtLabel;
    private final Map<String, String> fields;
    private final String fieldsJson;

    public AdminRecordView(Long id, String submitterUsername, String title, Instant createdAt, Map<String, String> fields, String fieldsJson) {
        this(id, submitterUsername, title, createdAt, createdAt, fields, fieldsJson);
    }

    public AdminRecordView(Long id, String submitterUsername, String title, Instant createdAt, Instant updatedAt, Map<String, String> fields, String fieldsJson) {
        this.id = id;
        this.submitterUsername = submitterUsername;
        this.title = title;
        this.createdAt = createdAt;
        this.createdAtLabel = createdAt == null ? "—" : DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
                .withZone(ZoneId.systemDefault()).format(createdAt);
        this.updatedAtLabel = updatedAt == null ? "—" : DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
                .withZone(ZoneId.systemDefault()).format(updatedAt);
        this.fields = fields;
        this.fieldsJson = fieldsJson;
    }

    public Long getId() { return id; }
    public String getSubmitterUsername() { return submitterUsername; }
    public String getTitle() { return title; }
    public Instant getCreatedAt() { return createdAt; }
    public String getCreatedAtLabel() { return createdAtLabel; }
    public String getUpdatedAtLabel() { return updatedAtLabel; }
    public Map<String, String> getFields() { return fields; }
    public String getFieldsJson() { return fieldsJson; }
}
