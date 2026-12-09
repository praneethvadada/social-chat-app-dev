package com.socialmedia.social.dto;

import java.time.LocalDateTime;

public class NotificationResponse {
    private Long id;
    private String type;
    private Long actorId;
    private String actorUsername;
    private String actorFullName;
    private String actorProfilePictureUrl;
    private Long targetId;
    private String content;
    private Boolean isRead;
    private LocalDateTime createdAt;
    // Viewer's relationship to the actor, so the app can show
    // "Follow back" / "Following" / "Requested" correctly.
    private Boolean viewerFollowsActor;
    private Boolean viewerRequestedActor;
    private Boolean actorIsPrivate;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public Long getActorId() { return actorId; }
    public void setActorId(Long actorId) { this.actorId = actorId; }
    public String getActorUsername() { return actorUsername; }
    public void setActorUsername(String actorUsername) { this.actorUsername = actorUsername; }
    public String getActorFullName() { return actorFullName; }
    public void setActorFullName(String actorFullName) { this.actorFullName = actorFullName; }
    public String getActorProfilePictureUrl() { return actorProfilePictureUrl; }
    public void setActorProfilePictureUrl(String actorProfilePictureUrl) { this.actorProfilePictureUrl = actorProfilePictureUrl; }
    public Long getTargetId() { return targetId; }
    public void setTargetId(Long targetId) { this.targetId = targetId; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Boolean getIsRead() { return isRead; }
    public void setIsRead(Boolean isRead) { this.isRead = isRead; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public Boolean getViewerFollowsActor() { return viewerFollowsActor; }
    public void setViewerFollowsActor(Boolean v) { this.viewerFollowsActor = v; }
    public Boolean getViewerRequestedActor() { return viewerRequestedActor; }
    public void setViewerRequestedActor(Boolean v) { this.viewerRequestedActor = v; }
    public Boolean getActorIsPrivate() { return actorIsPrivate; }
    public void setActorIsPrivate(Boolean v) { this.actorIsPrivate = v; }
}
