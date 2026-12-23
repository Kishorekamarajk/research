package gov.ssm.auth.repository;

import gov.ssm.auth.dao.PatentExtra;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatentExtraRepository extends JpaRepository<PatentExtra, Long> {
    List<PatentExtra> findAllByPatentIdIn(List<Long> patentIds);
    void deleteAllByPatent_Id(Long patentId);
}
