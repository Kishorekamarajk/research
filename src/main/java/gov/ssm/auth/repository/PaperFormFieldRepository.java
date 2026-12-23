package gov.ssm.auth.repository;

import gov.ssm.auth.dao.PaperFormField;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperFormFieldRepository extends JpaRepository<PaperFormField, Long> {
    List<PaperFormField> findAllByActiveTrueOrderByDisplayOrderAscIdAsc();
    List<PaperFormField> findAllByOrderByDisplayOrderAscIdAsc();
    boolean existsByLabelIgnoreCase(String label);
    boolean existsByFieldKey(String fieldKey);
    long countByActiveTrue();
}
