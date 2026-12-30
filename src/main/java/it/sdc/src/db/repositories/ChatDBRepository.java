package it.sdc.src.db.repositories;

import it.sdc.src.db.entities.ChatDB;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatDBRepository extends JpaRepository<ChatDB, UUID> {
    Optional<ChatDB> findByUser1_IdAndUser2_Id(UUID user1Id, UUID user2Id);

    @Query(value = """
        insert into src_chats (id, user1_id, user2_id)
        values (gen_random_uuid(), :user1Id, :user2Id)
        on conflict do nothing
        """, nativeQuery = true)
    @Modifying
    void insertIfAbsent(UUID user1Id, UUID user2Id);

    @Query("""
        select distinct c from ChatDB c
        where c.user1.id = :userId or c.user2.id = :userId
        """)
    List<ChatDB> findByUserId(UUID userId);
}
