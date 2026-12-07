# RChat release QA report (6-7 Dec 2026)

Tested on production (API at www.api.rchat.revolutionworldinc.com) with throwaway accounts, all since deleted.
Evidence: scripted API calls compared against direct database queries.

## Release decision: READY FOR INTERNAL / CLOSED TESTING. NOT yet ready for production review (items under "Blocking").

## Issues found and fixed (all deployed and re-tested)
| ID | Sev | Issue | Root cause | Fix |
|----|-----|-------|-----------|-----|
| 1 | P1 | Like counts wrong on production | Code relies on DB triggers; production DB had none | Triggers `trg_after_like_insert/delete` created, counts recomputed (backup table `posts_counts_backup_20261206`) |
| 2 | P1 | Comment counts lost under concurrent comments; replies orphaned on delete | Read-modify-write on `posts.comments_count` | Atomic update in `PostRepository.adjustCommentsCount`; delete removes replies |
| 3 | P0 | Any user could delete another user's profile and posts | `DELETE /profiles/user/{id}` had no owner check | Owner check in `UserProfileController` |
| 4 | P0 | `/profiles/create` open to anyone, unauthenticated | permitAll path | Now internal-only (`X-Internal-Secret`); auth-service sends it |
| 5 | P2 | OTP email flooding | No limit on send/resend | 5 per address/hour, 20 per IP/hour; password reset 5 per address/hour |
| 6 | P2 | 500 instead of 404/403/409 | Plain RuntimeExceptions | `ApiExceptionHandler` in social and chats services |
| 7 | P1 | Uploads over 1 MB failed on production | nginx default `client_max_body_size` | 110m on the API server block |
| 8 | P1 | Any user could delete any uploaded file | `DELETE /files` had no ownership check | Owner metadata on upload, checked on delete |
| 9 | P2 | Any file type accepted (html, svg, exe, apk...) | No validation | Extension allowlist; content type set server-side |
| 10 | P1 | Account deletion left posts, comments, likes, chat data behind | No cascades in DB | Full purge in social service; chat purge endpoint called by auth-service |
| 11 | P2 | Client IP for rate limits was spoofable | nginx appended to client X-Forwarded-For | nginx overwrites it with the real address |

## Test results (production API)
| Area | Result |
|------|--------|
| Likes/unlikes, duplicates, concurrency, DB agreement | PASS (29/29) |
| Comments, replies, permissions, concurrency, counts | PASS |
| Auth: wrong password, duplicates, unverified signup, lockout, enumeration | PASS |
| Authorization (IDOR) on profiles, tokens, internal endpoints | PASS after fixes |
| Chat: 1:1, duplicates, read receipts, group permissions (25 checks), blocking | PASS |
| Uploads: allowed/blocked types, ownership, 5 MB file | PASS (13/13) |
| Account deletion with data purge | PASS |
| Phone sign-up | Switched off (flag `kPhoneAuthEnabled`) |

## Added on the server
Daily database backup (03:15, 14 days kept, `/var/backups/rchat`), 5-minute health check (`/var/log/rchat-health.log`).
Public pages: /privacy and /delete-account on www.rchat.revolutionworldinc.com.

## Blocking / open items (need the owner)
1. Release signing: `android/key.properties` password does not open `/Users/praneeth/keys/upload-keystore.jks`; the release bundle compiled but could not be signed.
2. Rotate secrets (DB password, Firebase key, Agora certificate, JWT secret); untrack env files and `serviceAccountKey.json`.
3. Play Console forms: Data safety, Target audience / age rating, declare `USE_FULL_SCREEN_INTENT` (calls), camera and microphone use, foreground service; add the privacy and deletion URLs.
4. Test on real devices: calls (audio/video), push notifications, background/locked-screen calls, camera/mic release, Wi-Fi/mobile switching.
5. Backups are on the same server; copy them off-server.
6. Firewall (ufw) not enabled: server is shared, so ports used by other projects must be reviewed first.
7. Access tokens last 24 hours and stay valid after account deletion; consider 1-hour tokens plus refresh.
8. SMS (DLT) registration is needed before phone sign-in returns.
9. No load testing beyond 20 concurrent requests; no stress test run.
