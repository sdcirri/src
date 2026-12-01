package it.sdc.src.db.repositories;

import it.sdc.src.db.entities.UserSessionDB;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserSessionDBRepository extends JpaRepository<UserSessionDB, UUID> {
    @Query("""
        SELECT s FROM UserSessionDB s
        JOIN FETCH s.user
        WHERE s.accessToken = :token
    """)
    Optional<UserSessionDB> findByAccessToken(@Param("token") byte[] token);

    @Query("""
        SELECT s FROM UserSessionDB s
        JOIN FETCH s.user
        WHERE s.refreshToken = :token
    """)
    Optional<UserSessionDB> findByRefreshToken(@Param("token") byte[] token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM UserSessionDB s WHERE s.id = :id")
    Optional<UserSessionDB> findByIdForRefresh(@Param("id") UUID id);

    List<UserSessionDB> findAllByUser_Id(UUID userId);

    @Query("""
        SELECT s.id
        FROM UserSessionDB s
        WHERE s.refreshTokenExpires < CURRENT_TIMESTAMP
    """)
    List<UUID> findExpiredSessionIds();

        @Modifying
        @Query("""
        DELETE FROM UserSessionDB s
        WHERE s.refreshTokenExpires < CURRENT_TIMESTAMP
    """)
    int clearExpiredSessions();
}
