-- Performance indexes (step 4). Each matches a query the services run on almost every screen.
-- Safe to apply on a live database: adds lookups only, changes no data.
-- MySQL 8 has no CREATE INDEX IF NOT EXISTS; apply-indexes skips ones that already exist.

-- social_chats_db ---------------------------------------------------------------
-- 1:1 chat history, newest first (MessageRepository.findConversation*)
CREATE INDEX idx_msg_dm_time ON social_chats_db.messages (sender_id, receiver_id, created_at);
-- unread count per chat (countUnreadMessagesBetween / countUnreadInConversation)
CREATE INDEX idx_msg_unread_pair ON social_chats_db.messages (receiver_id, sender_id, is_read);
-- group messages, newest first (findByConversationIdOrderByCreatedAtDesc, paging)
CREATE INDEX idx_msg_conv_time ON social_chats_db.messages (conversation_id, created_at);
-- "my groups" (members by user)
CREATE INDEX idx_cm_user ON social_chats_db.conversation_members (user_id);
-- call history
CREATE INDEX idx_call_initiator ON social_chats_db.call_logs (initiator_id, created_at);
CREATE INDEX idx_call_receiver ON social_chats_db.call_logs (receiver_id, created_at);
CREATE INDEX idx_call_group ON social_chats_db.call_logs (group_id, status, created_at);
CREATE INDEX idx_cp_user ON social_chats_db.call_participants (user_id);

-- social_posts_db ---------------------------------------------------------------
-- feed: posts of people you follow / public posts, newest first
CREATE INDEX idx_posts_user_time ON social_posts_db.posts (user_id, created_at);
CREATE INDEX idx_posts_public_time ON social_posts_db.posts (is_public, created_at);
-- comments under a post, replies under a comment
CREATE INDEX idx_comments_post_time ON social_posts_db.comments (post_id, created_at);
CREATE INDEX idx_comments_parent ON social_posts_db.comments (parent_comment_id, created_at);
-- like counts per post/comment
CREATE INDEX idx_likes_target ON social_posts_db.likes (target_type, target_id);
-- statuses (moments): by author, and the expiry cleanup job
CREATE INDEX idx_status_user_time ON social_posts_db.statuses (user_id, created_at);
CREATE INDEX idx_status_expires ON social_posts_db.statuses (expires_at);
CREATE INDEX idx_sa_user ON social_posts_db.status_audience (user_id);
-- share counts, poll results
CREATE INDEX idx_shares_post ON social_posts_db.shares (post_id);
CREATE INDEX idx_pv_option ON social_posts_db.poll_votes (post_id, option_id);
