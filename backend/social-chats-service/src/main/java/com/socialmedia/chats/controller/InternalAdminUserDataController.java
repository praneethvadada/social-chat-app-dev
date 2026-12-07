package com.socialmedia.chats.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Account deletion: removes a user's chat data (messages sent or received, reactions, memberships, bans, join requests,
 * call records). Reports filed about content are kept for moderation. Guarded by InternalServiceAuthFilter
 * (X-Internal-Secret) because it sits under /internal/admin/**; auth-service calls it when an account is deleted.
 */
@RestController
@RequestMapping("/internal/admin/users")
public class InternalAdminUserDataController {
    private final JdbcTemplate jdbc;

    public InternalAdminUserDataController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @DeleteMapping("/{userId}/data")
    @Transactional
    public ResponseEntity<Map<String, Integer>> deleteUserData(@PathVariable Long userId) {
        Map<String, Integer> removed = new LinkedHashMap<>();
        removed.put("reactions", jdbc.update("DELETE FROM message_reactions WHERE user_id = ? OR message_id IN (SELECT id FROM (SELECT id FROM messages WHERE sender_id = ? OR receiver_id = ?) m)", userId, userId, userId));
        // Clear self-references so deleting a message never trips a reply foreign key.
        jdbc.update("UPDATE messages SET reply_to_message_id = NULL WHERE reply_to_message_id IN (SELECT id FROM (SELECT id FROM messages WHERE sender_id = ? OR receiver_id = ?) m)", userId, userId);
        removed.put("messages", jdbc.update("DELETE FROM messages WHERE sender_id = ? OR receiver_id = ?", userId, userId));
        removed.put("chatDeletions", jdbc.update("DELETE FROM chat_deletions WHERE user_id = ? OR other_user_id = ?", userId, userId));
        removed.put("memberships", jdbc.update("DELETE FROM conversation_members WHERE user_id = ?", userId));
        removed.put("bans", jdbc.update("DELETE FROM group_bans WHERE user_id = ?", userId));
        removed.put("joinRequests", jdbc.update("DELETE FROM group_join_requests WHERE user_id = ?", userId));
        removed.put("callParticipants", jdbc.update("DELETE FROM call_participants WHERE user_id = ?", userId));
        removed.put("callLogs", jdbc.update("DELETE FROM call_logs WHERE initiator_id = ? OR receiver_id = ?", userId, userId));
        return ResponseEntity.ok(removed);
    }
}
