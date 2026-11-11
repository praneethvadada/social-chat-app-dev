package com.socialmedia.admin.reports;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public final class ReportRepositories {
    private ReportRepositories() {}

    public interface Reports extends JpaRepository<Report, Long>, JpaSpecificationExecutor<Report> {
        boolean existsBySourceAndSourceReportId(String source, Long sourceReportId);

        @Query("select r.targetType, r.targetId, count(r) from Report r where r.targetId in :ids group by r.targetType, r.targetId")
        List<Object[]> countByTargets(@Param("ids") Collection<Long> ids);

        @Query("select r.reportedUserId, count(r) from Report r where r.reportedUserId in :ids group by r.reportedUserId")
        List<Object[]> receivedCounts(@Param("ids") Collection<Long> ids);
        List<Report> findTop10ByReportedUserIdOrderByCreatedAtDesc(Long reportedUserId);

        long countByTargetTypeAndTargetId(String targetType, Long targetId);
        long countByReporterId(Long reporterId);
        long countByReportedUserId(Long reportedUserId);
        List<Report> findTop20ByTargetTypeAndTargetIdOrderByCreatedAtDesc(String targetType, Long targetId);

        @Query("select count(distinct r.reporterId) from Report r where r.targetType = :t and r.targetId = :id")
        long distinctReporters(@Param("t") String type, @Param("id") Long id);

        @Query("select r from Report r where r.targetType = :t and r.targetId = :id and r.status in ('PENDING','ASSIGNED','UNDER_REVIEW','INVESTIGATING')")
        List<Report> openForTarget(@Param("t") String type, @Param("id") Long id);
    }

    public interface Events extends JpaRepository<ReportEvent, Long> {
        List<ReportEvent> findByReportIdOrderByCreatedAtAsc(Long reportId);
    }
}
