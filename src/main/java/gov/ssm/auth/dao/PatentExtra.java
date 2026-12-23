package gov.ssm.auth.dao;

import jakarta.persistence.*;

@Entity
@Table(name = "patent_extra", uniqueConstraints = @UniqueConstraint(name = "uk_patent_extra_record_field", columnNames = {"patent_record_id", "field_name"}))
public class PatentExtra {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "patent_record_id", nullable = false) private PatentInformation patent;
    @Column(name = "field_name", nullable = false, length = 255) private String fieldName;
    @Column(name = "field_value", columnDefinition = "jsonb") private String fieldValue;
    protected PatentExtra() {}
    public PatentExtra(PatentInformation patent, String fieldName, String fieldValue) { this.patent=patent; this.fieldName=fieldName; this.fieldValue=fieldValue; }
    public Long getId(){return id;} public PatentInformation getPatent(){return patent;} public String getFieldName(){return fieldName;} public String getFieldValue(){return fieldValue;}
}
