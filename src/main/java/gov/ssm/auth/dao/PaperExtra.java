package gov.ssm.auth.dao;

import jakarta.persistence.*;

@Entity
@Table(name = "paper_extra", uniqueConstraints = @UniqueConstraint(name = "uk_paper_extra_record_field", columnNames = {"paper_record_id", "field_name"}))
public class PaperExtra {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "paper_record_id", nullable = false) private PaperInformation paper;
    @Column(name = "field_name", nullable = false, length = 255) private String fieldName;
    @Column(name = "field_value", columnDefinition = "jsonb") private String fieldValue;
    protected PaperExtra() {}
    public PaperExtra(PaperInformation paper, String fieldName, String fieldValue) { this.paper=paper; this.fieldName=fieldName; this.fieldValue=fieldValue; }
    public Long getId(){return id;} public PaperInformation getPaper(){return paper;} public String getFieldName(){return fieldName;} public String getFieldValue(){return fieldValue;}
}
