package com.promptguard.repository;

import com.promptguard.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

/** Database access for {@link UserSession}. */
@Repository
public interface UserSessionRepository extends JpaRepository<UserSession, Long> {

    /**
     * "join fetch" loads the session AND its user in one query. The security filter runs
     * outside a transaction, so a lazy user loaded later would throw LazyInitializationException.
     */
    @Query("select s from UserSession s join fetch s.user where s.tokenHash = :hash")
    Optional<UserSession> findWithUserByTokenHash(@Param("hash") String tokenHash);

    /**
     * Bulk delete with ONE SQL statement ({@code @Modifying} = this query changes data).
     * The derived alternative {@code deleteByExpiresAtBefore} would load every row first and
     * delete them one by one.
     *
     * @return number of deleted sessions
     */
    @Modifying
    @Query("delete from UserSession s where s.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);

    @Modifying
    @Query("delete from UserSession s where s.tokenHash = :hash")
    int deleteByTokenHash(@Param("hash") String tokenHash);
}
