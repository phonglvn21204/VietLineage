package com.company.project.module.user.repository;

import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /**
     * Scalar lookup; never load User before acquiring its lock.
     */
    @Query("select u.id from User u where u.googleSubject = :subject")
    Optional<Long> findIdByGoogleSubject(@Param("subject") String subject);

    /**
     * Scalar id-only lookup by email: returns the identifier without loading
     * the User entity, so a later locked read ({@link #findByIdAndStatus})
     * stays the transaction's FIRST touch of that entity and returns the
     * freshly locked row instead of a stale copy already held in the
     * persistence context (pitfall documented on {@link #findByEmailAndStatus}).
     * Deliberate exception to the derived-query-only convention: an entity
     * finder or an interface projection would still load the entity and
     * reintroduce that staleness.
     */
    @Query("select u.id from User u where u.email = :email")
    Optional<Long> findIdByEmail(@Param("email") String email);

    Page<User> findByStatus(UserStatus status, Pageable pageable);

    /**
     * Same lock as {@link #findByIdAndStatus}, looked up by email for login.
     * Callers must ensure this is the transaction's FIRST touch of the user
     * entity: a previously loaded (possibly stale) copy in the persistence
     * context would be returned instead of the freshly locked row. Resolve
     * existence beforehand with the scalar {@code existsByEmail}, which loads
     * no entity.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findByEmailAndStatus(String email, UserStatus status);

    /**
     * Derived query with a row-level write lock on the user row. Used as the
     * serialization point between change-password and refresh: both lock the
     * same pre-existing user row first (token rows alone cannot serialize
     * because a concurrent refresh may insert a successor row invisible to an
     * already-started SELECT under READ_COMMITTED).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findByIdAndStatus(Long id, UserStatus status);

    /**
     * Returns {@code true} when another user (id != {@code excludeUserId}) has
     * already verified the same phone number (via the verifiedPhone column).
     * Used as a fast conflict check before the Twilio round-trip.
     * The definitive guard is the DB-level UNIQUE constraint.
     */
    boolean existsByVerifiedPhoneAndIdNot(String verifiedPhone, Long excludeUserId);

    /**
     * Platform-admin listing: combine optional status/role filters with an
     * email substring search. All parameters are bounded by the caller.
     */
    @Query("select u from User u where (:status is null or u.status = :status) "
            + "and (:role is null or u.platformRole = :role) "
            + "and (:email is null or lower(u.email) like lower(concat('%', cast(:email as string), '%')))")
    Page<User> searchForAdministration(@Param("status") UserStatus status, @Param("role") PlatformRole role,
            @Param("email") String email, Pageable pageable);

    /**
     * Counts OTHER active platform administrators. A ban/unban writer must
     * call this under its own user lock for the last-admin protection to
     * serialize with concurrent role or status writers.
     */
    long countByPlatformRoleAndStatusAndIdNot(PlatformRole role, UserStatus status, Long id);

    /**
     * Row-level write lock used by platform-admin status changes. Callers must
     * ensure this is the transaction's first touch of the entity.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findLockedById(@Param("id") Long id);
}

