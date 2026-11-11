package com.socialmedia.admin.repository;

import com.socialmedia.admin.entity.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public final class Repos {
    private Repos() {}

    public interface AdminAccounts extends JpaRepository<AdminAccount, Long> {
        @Query("select a from AdminAccount a where lower(a.email) = lower(:id) or lower(a.username) = lower(:id)")
        Optional<AdminAccount> findByIdentifier(@Param("id") String identifier);
        boolean existsByEmailIgnoreCase(String email);
        boolean existsByUsernameIgnoreCase(String username);
        @Query("select a from AdminAccount a where (:q is null or lower(a.email) like :q or lower(a.username) like :q or lower(a.displayName) like :q)")
        Page<AdminAccount> search(@Param("q") String q, Pageable p);
    }

    public interface AdminRoles extends JpaRepository<AdminRole, Long> {
        Optional<AdminRole> findByName(String name);
    }

    public interface AdminSessions extends JpaRepository<AdminSession, Long> {
        Optional<AdminSession> findByRefreshHash(String hash);
        @Modifying
        @Query("update AdminSession s set s.revokedAt = :now where s.adminId = :adminId and s.revokedAt is null")
        int revokeAllFor(@Param("adminId") Long adminId, @Param("now") Instant now);
    }

    /** Read + insert only: no update/delete methods are exposed on purpose. */
    public interface AuditLogs extends Repository<AuditLog, Long> {
        AuditLog save(AuditLog log);
        @Query("""
            select l from AuditLog l where (:adminId is null or l.adminId = :adminId)
              and (:action is null or l.action = :action)
              and (:targetType is null or l.targetType = :targetType)
              and (:targetId is null or l.targetId = :targetId)
              and l.createdAt >= :from and l.createdAt < :to""")
        Page<AuditLog> search(@Param("adminId") Long adminId, @Param("action") String action,
                              @Param("targetType") String targetType, @Param("targetId") String targetId,
                              @Param("from") Instant from, @Param("to") Instant to, Pageable p);
    }
}
