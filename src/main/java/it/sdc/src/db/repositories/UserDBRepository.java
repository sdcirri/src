package it.sdc.src.db.repositories;

import it.sdc.src.db.entities.UserDB;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserDBRepository extends JpaRepository<UserDB, UUID> {
    Optional<UserDB> findByUsername(String username);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT u FROM UserDB u WHERE u.username = :username")
    Optional<UserDB> findByUsernameForAuth(@Param("username") String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserDB u WHERE u.id = :id")
    Optional<UserDB> findByIdForPasswordChange(@Param("id") UUID id);

    @Query("""
        SELECT u FROM UserDB u WHERE u.id != :currentUserId
            AND lower(u.username) LIKE concat(:query, '%')
            ORDER BY u.username ASC
    """)
    List<UserDB> searchByUsername(
            @Param("query") String query,
            @Param("currentUserId") UUID currentUserId,
            Pageable pageable
    );

    boolean existsByUsername(String username);
}
