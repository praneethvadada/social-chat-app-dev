package com.socialmedia.social.repository;

import com.socialmedia.social.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    Page<Notification> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    boolean existsByUserIdAndTypeAndTargetIdAndContentAndCreatedAtAfter(Long userId, String type, Long targetId, String content, java.time.LocalDateTime after);
}
