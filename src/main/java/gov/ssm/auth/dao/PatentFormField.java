package gov.ssm.auth.dao;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "patent_form_field", uniqueConstraints = {
        @UniqueConstraint(name = "uk_patent_form_field_label", columnNames = "label"),
        @UniqueConstraint(name = "uk_patent_form_field_key", columnNames = "field_key")
})
public class PatentFormField {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String label;

    @Column(name = "field_key", nullable = false, length = 80)
    private String fieldKey;

    @Column(name = "input_type", nullable = false, length = 20)
    private String inputType;

    @Column(name = "options_text", nullable = false, length = 500)
    private String optionsText;

    @Column(nullable = false)
    private boolean required;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PatentFormField() {}

    public PatentFormField(String label, String fieldKey, String inputType, String optionsText, boolean required, int displayOrder) {
        this.label = label;
        this.fieldKey = fieldKey;
        this.inputType = inputType;
        this.optionsText = optionsText == null ? "" : optionsText;
        this.required = required;
        this.active = true;
        this.displayOrder = displayOrder;
    }

    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public void setActive(boolean active) { this.active = active; }

    public Long getId() { return id; }
    public String getLabel() { return label; }
    public String getFieldKey() { return fieldKey; }
    public String getInputType() { return inputType; }
    public String getOptionsText() { return optionsText; }
    public List<String> getOptions() { return Arrays.stream(optionsText.split(",")).map(String::trim).filter(value -> !value.isEmpty()).toList(); }
    public boolean isRequired() { return required; }
    public boolean isActive() { return active; }
    public int getDisplayOrder() { return displayOrder; }
}
