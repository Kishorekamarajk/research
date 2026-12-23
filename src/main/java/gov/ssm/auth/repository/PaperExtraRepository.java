package gov.ssm.auth.repository;

import gov.ssm.auth.dao.PaperExtra;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperExtraRepository extends JpaRepository<PaperExtra, Long> {
    List<PaperExtra> findAllByPaperIdIn(List<Long> paperIds);
    void deleteAllByPaper_Id(Long paperId);
}
