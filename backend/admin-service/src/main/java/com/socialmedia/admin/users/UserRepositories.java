package com.socialmedia.admin.users;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public final class UserRepositories {
    private UserRepositories() {}

    public interface Actions extends JpaRepository<ModerationAction, Long> {
        Optional<ModerationAction> findByIdempotencyKey(String key);
        List<ModerationAction> findByUserIdOrderByCreatedAtDesc(Long userId);
        List<ModerationAction> findByUserIdAndStatus(Long userId, String status);
        List<ModerationAction> findByTargetTypeAndTargetIdOrderByCreatedAtDesc(String targetType, String targetId);
        List<ModerationAction> findByTargetTypeAndTargetIdAndStatus(String targetType, String targetId, String status);
        Optional<ModerationAction> findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc(String targetType, String targetId, Collection<String> types);

        @Query("select a.userId, count(a) from ModerationAction a where a.userId in :ids and a.actionType = 'WARNING' group by a.userId")
        List<Object[]> warningCounts(@Param("ids") Collection<Long> ids);
        @Query("select a.userId, count(a) from ModerationAction a where a.userId in :ids and a.actionType <> 'WARNING' and a.actionType <> 'CONTENT_RESTORE' group by a.userId")
        List<Object[]> violationCounts(@Param("ids") Collection<Long> ids);

        @Query("select a from ModerationAction a where a.status = 'ACTIVE' and a.expiresAt is not null and a.expiresAt <= :now")
        List<ModerationAction> expired(@Param("now") Instant now);
    }

    public interface Notes extends JpaRepository<UserNote, Long> {
        List<UserNote> findByUserIdOrderByCreatedAtDesc(Long userId);
    }
}
