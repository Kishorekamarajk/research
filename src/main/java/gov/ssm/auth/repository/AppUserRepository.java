package gov.ssm.auth.repository;

import gov.ssm.auth.dao.AppUser;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    @org.springframework.data.jpa.repository.Query("select u from AppUser u where lower(u.email) = lower(:email) or lower(u.legacyEmail) = lower(:email)")
    Optional<AppUser> findByEmailIgnoreCase(@org.springframework.data.repository.query.Param("email") String email);

    @org.springframework.data.jpa.repository.Query(value = "select username from user_credential where lower(mail_id) = lower(:email) and username is not null and btrim(username) <> ''", nativeQuery = true)
    Optional<String> findAuthorUsernameByMailId(@org.springframework.data.repository.query.Param("email") String email);

    @org.springframework.data.jpa.repository.Query("select u from AppUser u where (lower(coalesce(u.username, '')) like lower(concat('%', :query, '%')) or lower(coalesce(u.email, '')) like lower(concat('%', :query, '%'))) order by u.username, u.email")
    java.util.List<AppUser> findAuthorNameSuggestions(
            @org.springframework.data.repository.query.Param("query") String query, Pageable pageable);

    @org.springframework.data.jpa.repository.Query(value = "select u from AppUser u where lower(u.email) like lower(concat('%', :email, '%'))",
            countQuery = "select count(u) from AppUser u where lower(u.email) like lower(concat('%', :email, '%'))")
    Page<AppUser> findByEmailContainingIgnoreCase(@org.springframework.data.repository.query.Param("email") String email, Pageable pageable);

}
