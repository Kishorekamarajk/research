package gov.ssm.auth.repository;

import gov.ssm.auth.dao.PaperInformation;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperInformationRepository extends JpaRepository<PaperInformation, Long> {
    @Modifying @Query("delete from PaperInformation p where p.id = :id and p.user.id = :userId")
    int deleteOwnedById(@Param("id") Long id, @Param("userId") Long userId);
    @Modifying @Query("delete from PaperInformation p where p.id = :id")
    int deleteAnyById(@Param("id") Long id);

    @Query("select count(p) from PaperInformation p where p.paperTitle is not null and trim(p.paperTitle) <> ''")
    long countWithNonBlankTitle();

    List<PaperInformation> findByUser_IdOrderByCreatedAtDesc(Long userId);
    java.util.Optional<PaperInformation> findFirstByPaperTitleIgnoreCaseOrderByIdAsc(String paperTitle);
    List<PaperInformation> findAllByUserIsNull();
    @EntityGraph(attributePaths = "user") List<PaperInformation> findAllByOrderByCreatedAtDesc();
    @Query(value = "SELECT DISTINCT p.* FROM paper_information p LEFT JOIN LATERAL regexp_split_to_table(COALESCE(p.other_author, ''), '[,;]') AS coauthor(name) ON TRUE WHERE (:username IS NOT NULL AND btrim(:username) <> '' AND (lower(btrim(p.first_author)) = lower(btrim(:username)) OR (SELECT array_agg(DISTINCT token ORDER BY token) FROM regexp_split_to_table(lower(regexp_replace(p.first_author, '[^[:alnum:]]+', ' ', 'g')), '\\s+') token WHERE token <> '') = (SELECT array_agg(DISTINCT token ORDER BY token) FROM regexp_split_to_table(lower(regexp_replace(:username, '[^[:alnum:]]+', ' ', 'g')), '\\s+') token WHERE token <> ''))) OR (:username IS NOT NULL AND btrim(:username) <> '' AND (lower(btrim(coauthor.name)) = lower(btrim(:username)) OR (SELECT array_agg(DISTINCT token ORDER BY token) FROM regexp_split_to_table(lower(regexp_replace(coauthor.name, '[^[:alnum:]]+', ' ', 'g')), '\\s+') token WHERE token <> '') = (SELECT array_agg(DISTINCT token ORDER BY token) FROM regexp_split_to_table(lower(regexp_replace(:username, '[^[:alnum:]]+', ' ', 'g')), '\\s+') token WHERE token <> ''))) OR (:username IS NOT NULL AND btrim(:username) <> '' AND EXISTS (SELECT 1 FROM paper_extra pe CROSS JOIN LATERAL regexp_split_to_table(pe.field_value #>> '{}', '[,;]') AS extra_author(name) WHERE pe.paper_record_id = p.id AND lower(pe.field_name) LIKE '%author%' AND (lower(btrim(extra_author.name)) = lower(btrim(:username)) OR (SELECT array_agg(DISTINCT token ORDER BY token) FROM regexp_split_to_table(lower(regexp_replace(extra_author.name, '[^[:alnum:]]+', ' ', 'g')), '\\s+') token WHERE token <> '') = (SELECT array_agg(DISTINCT token ORDER BY token) FROM regexp_split_to_table(lower(regexp_replace(:username, '[^[:alnum:]]+', ' ', 'g')), '\\s+') token WHERE token <> '')))) ORDER BY p.created_at DESC", nativeQuery = true)
    List<PaperInformation> findForUser(@Param("userId") Long userId, @Param("username") String username);

    @Query("select p from PaperInformation p where lower(p.paperTitle) like lower(concat('%', :query, '%')) order by p.paperTitle, p.createdAt desc")
    List<PaperInformation> findTitleSuggestions(@Param("query") String query, @Param("email") String ignoredEmail, Pageable pageable);

    @Query("select case when count(p) > 0 then true else false end from PaperInformation p where lower(p.paperTitle) = lower(:title) and lower(p.user.email) = lower(:email)")
    boolean existsByEmailAndTitleIgnoreCase(@Param("email") String email, @Param("title") String title);

    @Query("select case when count(p) > 0 then true else false end from PaperInformation p where lower(p.paperTitle) = lower(:title)")
    boolean existsByTitleIgnoreCase(@Param("title") String title);

    @Query(value = "SELECT DISTINCT TRIM(author_name) FROM paper_information p CROSS JOIN LATERAL regexp_split_to_table(concat_ws(',', p.first_author, p.other_author), '[,;]') author_name WHERE TRIM(author_name) <> '' AND lower(TRIM(author_name)) LIKE lower(concat('%', :query, '%')) ORDER BY TRIM(author_name)", nativeQuery = true)
    List<String> findAuthorSuggestions(@Param("query") String query, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    @Query("select p from PaperInformation p left join p.user u where (:query = '' or lower(p.paperTitle) like lower(concat('%', :query, '%')) or lower(coalesce(u.email, '')) like lower(concat('%', :query, '%')))")
    Page<PaperInformation> searchAdmin(@Param("query") String query, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    @Query("select p from PaperInformation p left join p.user u where (:query = '' or lower(p.paperTitle) like lower(concat('%', :query, '%')) or lower(coalesce(u.email, '')) like lower(concat('%', :query, '%')))")
    Page<PaperInformation> searchAdmin(@Param("query") String query, @Param("startDate") java.time.Instant ignoredStart,
            @Param("endDate") java.time.Instant ignoredEnd, Pageable pageable);

    @Query(value = "SELECT DISTINCT publication_year FROM paper_information WHERE publication_year IS NOT NULL ORDER BY publication_year DESC", nativeQuery = true)
    List<Integer> findSubmissionYears();
}
