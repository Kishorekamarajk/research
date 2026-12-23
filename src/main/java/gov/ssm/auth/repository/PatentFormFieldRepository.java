package gov.ssm.auth.repository;

import gov.ssm.auth.dao.PatentFormField;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatentFormFieldRepository extends JpaRepository<PatentFormField, Long> {
    List<PatentFormField> findAllByActiveTrueOrderByDisplayOrderAscIdAsc();
    List<PatentFormField> findAllByOrderByDisplayOrderAscIdAsc();
    boolean existsByLabelIgnoreCase(String label);
    boolean existsByFieldKey(String fieldKey);
    long countByActiveTrue();
}
