package gov.ssm.auth.repository;

import gov.ssm.auth.dao.PatentInformation;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatentInformationRepository extends JpaRepository<PatentInformation, Long> {
    @Modifying @Query("delete from PatentInformation p where p.id = :id and p.user.id = :userId")
    int deleteOwnedById(@Param("id") Long id, @Param("userId") Long userId);
    @Modifying @Query("delete from PatentInformation p where p.id = :id")
    int deleteAnyById(@Param("id") Long id);
    List<PatentInformation> findByUser_IdOrderByCreatedAtDesc(Long userId);
    List<PatentInformation> findAllByUserIsNull();
    @EntityGraph(attributePaths = "user") List<PatentInformation> findAllByOrderByCreatedAtDesc();
    @Query(value = "SELECT DISTINCT p.* FROM patent_information p LEFT JOIN LATERAL regexp_split_to_table(COALESCE(p.inventor, ''), '[,;]') AS inventor_name(name) ON TRUE WHERE p.user_id = :userId OR (:username IS NOT NULL AND btrim(:username) <> '' AND lower(btrim(inventor_name.name)) = lower(btrim(:username))) OR (:username IS NOT NULL AND btrim(:username) <> '' AND EXISTS (SELECT 1 FROM patent_extra pe CROSS JOIN LATERAL regexp_split_to_table(pe.field_value #>> '{}', '[,;]') AS extra_inventor(name) WHERE pe.patent_record_id = p.id AND lower(pe.field_name) LIKE '%inventor%' AND lower(btrim(extra_inventor.name)) = lower(btrim(:username)))) ORDER BY p.created_at DESC", nativeQuery = true)
    List<PatentInformation> findForUser(@Param("userId") Long userId, @Param("username") String username);
    @Query("select p from PatentInformation p where p.patentTitle is not null and lower(p.patentTitle) like lower(concat('%', :query, '%')) order by p.patentTitle, p.createdAt desc")
    List<PatentInformation> findTitleSuggestions(@Param("query") String query, Pageable pageable);
    @Query("select case when count(p) > 0 then true else false end from PatentInformation p where lower(p.patentNumber) = lower(:patentNumber) and lower(p.user.email) = lower(:email)")
    boolean existsByUserEmailAndPatentNumber(@Param("email") String email, @Param("fieldKey") String ignoredFieldKey, @Param("patentNumber") String patentNumber);
    @Query("select case when count(p) > 0 then true else false end from PatentInformation p where lower(p.patentTitle) = lower(:title) and lower(p.user.email) = lower(:email)")
    boolean existsByEmailAndTitleIgnoreCase(@Param("email") String email, @Param("title") String title);
    @EntityGraph(attributePaths = "user")
    @Query("select p from PatentInformation p left join p.user u where (:query = '' or lower(p.patentTitle) like lower(concat('%', :query, '%')) or lower(coalesce(u.email, '')) like lower(concat('%', :query, '%')))")
    Page<PatentInformation> searchAdmin(@Param("query") String query, Pageable pageable);
    @EntityGraph(attributePaths = "user")
    @Query("select p from PatentInformation p left join p.user u where (:query = '' or lower(p.patentTitle) like lower(concat('%', :query, '%')) or lower(coalesce(u.email, '')) like lower(concat('%', :query, '%')))")
    Page<PatentInformation> searchAdmin(@Param("query") String query, @Param("startDate") java.time.Instant ignoredStart,
            @Param("endDate") java.time.Instant ignoredEnd, Pageable pageable);
    @Query(value = "SELECT DISTINCT EXTRACT(YEAR FROM filed_date)::int FROM patent_information WHERE filed_date IS NOT NULL ORDER BY 1 DESC", nativeQuery = true)
    List<Integer> findSubmissionYears();
}
