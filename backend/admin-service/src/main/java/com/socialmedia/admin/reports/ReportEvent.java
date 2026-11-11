package com.socialmedia.admin.reports;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity @Table(name = "report_events") @Getter @Setter
public class ReportEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "report_id", nullable = false) private Long reportId;
    @Column(name = "admin_id") private Long adminId;
    @Column(name = "admin_name") private String adminName;
    @Column(name = "event_type", nullable = false) private String eventType;
    @Column(name = "from_value") private String fromValue;
    @Column(name = "to_value") private String toValue;
    @Column(length = 2000) private String body;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
}
