package com.socialmedia.admin.users;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity @Table(name = "user_notes") @Getter @Setter
public class UserNote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(name = "admin_id", nullable = false) private Long adminId;
    @Column(name = "admin_name", nullable = false) private String adminName;
    @Column(nullable = false, length = 2000) private String note;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
}
