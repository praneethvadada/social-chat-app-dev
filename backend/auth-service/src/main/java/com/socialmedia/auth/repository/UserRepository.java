package com.socialmedia.auth.repository;

import com.socialmedia.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    java.util.List<User> findByDeletionScheduledAtLessThanEqual(java.time.LocalDateTime t);
    java.util.List<User> findByDeletionScheduledAtBetween(java.time.LocalDateTime from, java.time.LocalDateTime to);
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    Optional<User> findByPhoneNumber(String phoneNumber);
    Boolean existsByUsername(String username);
    Boolean existsByEmail(String email);
    Boolean existsByPhoneNumber(String phoneNumber);
    Optional<User> findByFcmToken(String fcmToken); // ✅ Fix for duplicate calls
}
