package com.socialmedia.admin.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Entity @Table(name = "admin_roles") @Getter @Setter
public class AdminRole {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true) private String name;
    @Column(nullable = false) private String description;
    @Column(name = "rank_level", nullable = false) private int rankLevel;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "admin_role_permissions",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    private Set<AdminPermission> permissions = new HashSet<>();
}
