package com.socialmedia.admin.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity @Table(name = "admin_permissions") @Getter @Setter
public class AdminPermission {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "permission_key", nullable = false, unique = true) private String permissionKey;
    @Column(nullable = false) private String description;
}
