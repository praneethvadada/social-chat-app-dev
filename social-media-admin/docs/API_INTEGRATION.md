# API Integration — findings from repository inspection

## Existing services (all MySQL, **separate databases**, no cross-DB joins)
| Service | Port | DB | Relevant today |
|---|---|---|---|
| auth-service | 8081 | `auth_db` | `users` (enabled, accountNonLocked, `user_roles`), device sessions, JWT (HS256, claims `userId`,`sid`) |
| social-service | 8082 | `social_posts_db` | posts, comments, statuses (stories), follows, **`reports`** |
| social-chats-service | 8083 | `social_chats_db` | messages, conversations (DIRECT/GROUP), members, bans |
| api-gateway | 8080 | – | routes `/api/auth/**`, `/api/social/**`, `/api/calls/**`, `/ws/**` |

## What exists vs. what the spec needs (gap analysis)
- **Reports**: only `POST /reports` (user-facing). Targets limited to USER/POST/COMMENT; statuses PENDING/REVIEWED/ACTION_TAKEN/DISMISSED; no priority, severity, assignee, notes, chat/group/story targets. → needs extension.
- **User moderation state**: no banned/suspended/restricted status or expiry. Only `enabled`/`accountNonLocked`. → new `moderation_actions` + enforcement checks in all three services.
- **Content moderation**: posts/comments have no hidden/removed flag; statuses and messages have `is_deleted`. → add moderation flag columns.
- **Admin identity**: every JWT filter grants `ROLE_USER` to any valid token. No admin concept. → admin must NOT reuse mobile tokens.
- **Appeals, policies, audit log, admin notifications, evidence snapshots**: do not exist.
- **Service-to-service auth**: `X-Internal-Secret` header already used (auth-service `InternalServiceAuthFilter`). Reuse this for admin-service → services calls.

## Chosen architecture
A new **`admin-service`** (Spring Boot, own DB `admin_db`) owns: admin accounts/roles/permissions, admin JWT (separate secret + `aud=admin`), audit log, moderation actions, policies, appeals, notes, evidence snapshots, admin notifications. It reads/enforces on the three existing services through new **internal-secret-protected** endpoints added to each (e.g. `POST /internal/moderation/posts/{id}/hide`). Rationale: existing data is split across three DBs, and privileged state must not live in services reachable by mobile JWTs.

## Frontend ⇄ backend contract
Base path `/api/admin` (gateway route to admin-service to be added). Contract is the one in the product spec; implemented incrementally per phase. Auth endpoints used by the frontend now:
- `POST /auth/login` → `{accessToken, expiresInSeconds, admin}` or `{mfaRequired, mfaChallengeToken}`; sets httpOnly `SameSite=Strict` refresh cookie
- `POST /auth/mfa/verify`, `POST /auth/refresh` (cookie), `GET /auth/me`, `POST /auth/logout`
- `GET /dashboard/overview?from&to` → `DashboardOverview` (see `src/types/api.ts`)

Security requirements on the backend: reject requests lacking `X-Requested-With: admin-panel` on cookie-authenticated endpoints (CSRF), per-IP/account rate limiting on login, server-side permission check on every endpoint, audit every sensitive read.


## admin-service (implemented) — `backend/admin-service`, port 8084, context path `/api/admin`
Gateway route `/api/admin/**` → admin-service (no retry filter: admin writes are not idempotent).

| Endpoint | Permission | Status |
|---|---|---|
| `POST /auth/login`, `POST /auth/refresh`, `GET /auth/me`, `POST /auth/logout` | public / authenticated | **done, tested over HTTP** |
| `POST /auth/mfa/verify` | – | returns 501 (fails closed); MFA not implemented |
| `GET /dashboard/overview` | `dashboard.view` | done; needs the 3 services running. Returns 503 naming the failed service, never zeros |
| `GET /audit-logs` (filters: adminId, action, targetType, targetId, from, to, page, size) | `audit.view` | done |
| `GET/POST /administrators`, `PATCH/DELETE /administrators/{id}` | `admins.manage` | done (DELETE = deactivate + revoke sessions) |
| `GET /reports` (q, targetType, category, priority, severity, status[], assignedTo, reportedUserId, reporterId, multipleOnly, from, to, sort, dir, page, size) | `reports.view` | **done, tested** |
| `GET /reports/{id}` (evidence snapshot, timeline, related reports; audited as REPORT_VIEWED) | `reports.view` | **done, tested** |
| `PATCH /reports/{id}/assign|priority|status`, `POST /reports/{id}/escalate|resolve|reject|notes`, `GET /reports/assignees`, `POST /reports/sync` | `reports.manage` | **done, tested** |
| `GET /users` (q, status, sort, dir, page, size), `GET /users/{id}` | `users.view` (email/phone masked without `users.pii.view`) | **done, tested** |
| `POST /users/{id}/warn|suspend|ban|restrict|restore|revoke-sessions` | `users.enforce` (ban / lifting a ban: rank ≥ ADMIN) | **done, tested** |
| `POST /users/{id}/notes` | `users.enforce` or `reports.manage` | **done** |
| `GET /posts`, `GET /posts/{id}`, `POST /posts/{id}/hide|remove|restrict|restore|review` | `posts.moderate` | **done, tested** |
| `GET /comments`, `GET /comments/{id}` (with thread), `POST /comments/{id}/hide|remove|restore|review` | `comments.moderate` | **done, tested** |
| `GET /chats/reported-messages` (metadata only) | `reports.view` | **done, tested** |
| `GET /chats/reports/{reportId}/evidence` (header `X-Access-Reason` required) | `chats.evidence.view` | **done, tested** |
| `POST /chats/messages/{messageId}/remove|restore` (`{reportId, reason}`) | `chats.evidence.view` | **done, tested** |
| `GET /stories`, `GET /stories/{id}`, `POST /stories/{id}/remove|restore|review` | `stories.moderate` | **done, tested** |
| `GET /groups`, `GET /groups/{id}`, `POST /groups/{id}/restrict|suspend|restore` | `groups.moderate` | **done, tested** |
| Appeals (`/appeals`) | `appeals.review` | **implemented** (see "Appeals") |
| Moderation policies (`/policies`) | `policies.manage` / `policies.approve` | **implemented** (see "Policies") |
| Moderation actions (`/moderation`) | `reports.view` | **implemented** (read-only; see "Moderation actions list") |
| Notifications (`/notifications`) | any signed-in admin | **implemented** (see "Notifications and settings") |
| Settings (`/settings`) | `settings.manage` | **implemented** |

Known simplifications: `highPriority` report count is always 0 (existing reports have no priority field); dashboard totals are all-time (date range not yet applied); dashboard "suspended/banned" read `moderation_actions`, which nothing writes to yet, so they are 0 until enforcement is built.

Added to existing services (read-only, aggregate counts, protected by `X-Internal-Secret`, never routed by the gateway):
`GET /internal/admin/stats` in auth-service, social-service, social-chats-service.

### Security properties (verified)
Separate JWT secret + `aud=admin-panel` (mobile tokens rejected) · session + admin status re-checked in DB on every request (deactivation/revocation immediate) · rotating single-use refresh tokens with reuse detection (revokes all sessions) · httpOnly SameSite=Strict refresh cookie · `X-Requested-With` required on all non-GET · login rate limit (10/15 min per IP and per identifier) and 5-failure lockout · role-rank hierarchy (cannot grant/modify equal or higher rank, or self) · append-only audit log enforced by DB triggers.


## Reports module — design notes
- **Source of truth for filing** stays in social-service (`reports`, created by the mobile app). admin-service **ingests** them (`GET /internal/admin/reports` feed, polled every 30 s and on `POST /reports/sync`) into `admin_db.reports`, so filtering/paging is one local query. Idempotent (unique `source_report_id`), resumable (cursor row, locked `FOR UPDATE`).
- **Evidence** (public content text/media keys/profile) is snapshotted at ingestion, so it survives deletion of the content. Private chat evidence is NOT in this feed (chat reports don't exist yet).
- **Priority/severity** derive from the reason (VIOLENCE→CRITICAL; NUDITY/HATE_SPEECH/HARASSMENT/SCAM→HIGH; IMPERSONATION→MEDIUM; SPAM/OTHER→LOW). ≥3 distinct reporters on one target raises its open reports to at least HIGH.
- **Workflow** is a server-side state machine (`ReportService.TRANSITIONS`). Every write needs `version` (optimistic lock → 409 on stale) and a `reason` (≥3 chars), and writes an audit row plus a timeline event.
- **Moderator scoping**: roles with `reports.manage` and rank < 60 see only unassigned + own reports (others return 404), must claim before acting, may only assign to themselves, and cannot record decisions needing permissions they lack (e.g. USER_BANNED needs `users.enforce`) — they escalate. Escalation unassigns and returns the case to the senior queue.
- **Not yet applied**: resolving with e.g. USER_BANNED only *records* the decision. Real enforcement (backend + mobile) comes with User/Content management. The UI says so. Statuses are also not yet written back to the mobile-facing `reports.status`.
- **Not built**: mark-duplicate / link-related (related reports are listed), request-more-information, assignee names in the list (IDs shown), saved filter presets, CSV export, chat/group/story/media report types.
- **Timezone assumption**: social-service `LocalDateTime` values are treated as UTC (matches `serverTimezone=UTC` in its datasource URL).


## Users module — design and enforcement
**Source of truth.** `admin_db.moderation_actions` is the history (who, why, when, expiry, reversal). The *effective* state is a projection pushed to **auth-service** (`user_restrictions`, one row per restriction with its own expiry). Enforcement therefore never depends on the admin UI or on admin-service being up.

**Push model.** After an action commits, admin-service recomputes the user's *full* desired restriction set and `PUT`s it to auth-service (idempotent). The response says `APPLIED` or `PENDING_RETRY`; a failed push leaves the user in `enforcement_dirty` and a 30 s scheduler retries. The same sweep marks expired actions `EXPIRED`.

**Where it bites (verified against live services):**
| Restriction | Enforced in |
|---|---|
| SUSPENDED / BANNED | auth-service: every login path (password, 2FA, web-session confirm) and `/refresh` return 403 `ACCOUNT_DISABLED`; all live sessions are revoked, so social/chats reject the old token (~15 s session-cache window) |
| POSTING, COMMENTING | social-service `PostService.createPost`, `CommentService.createComment` → 403 |
| MESSAGING | chats-service `MessageService.sendMessage` / `sendGroupMessage` → 403 (**compiled, not run**) |
| GROUP_CREATION | chats-service `ConversationService.createGroup` → 403 (**compiled, not run**) |
| ACCOUNT_RESTRICTED | blocks all four of the above |

social/chats look restrictions up via `GET /internal/admin/users/{id}/restrictions` (10 s cache, **fail-open** if auth-service is unreachable, same policy as the existing session check).

**Safety rules:** ban needs ADMIN+ rank, the exact username typed, and an evidence reference; suspensions max 365 days (use a ban beyond that); duplicate active suspension/ban → 409; `Idempotency-Key` header makes retries/double-clicks create one action; every action requires a reason and is audited (`USER_WARNED/SUSPENDED/BANNED/RESTRICTED/RESTORED/SESSIONS_REVOKED/NOTE_ADDED`, `USER_VIEWED` records whether PII was shown). Reports never trigger any of this automatically.

**Not done / known gaps**
- `notificationMessage` is stored but **not delivered** to the user (no push/in-app notification wiring yet).
- Chats-service enforcement and the new auth `user_restrictions` table were compiled but chats-service was not run in tests. `user_restrictions` is created at auth-service startup (`CREATE TABLE IF NOT EXISTS`); a matching script should be added to `backend/migrations/`.
- Legacy JWTs without a `sid` claim are not revoked by session revocation (pre-existing behaviour).
- "Deactivated/Deleted" statuses: only `enabled=false` maps to DEACTIVATED; there is no deleted flag in the schema.
- Linking an enforcement action back to the report that triggered it only stores `relatedReportId`; the report page does not yet offer "act on user".
- The appeals list on the user page reads `user_appeals`, now written by the Appeals module.


## Posts & comments moderation — design and enforcement
**Where state lives.** social-service owns content and got a `moderation_status` column on `posts` and `comments` (`VISIBLE | HIDDEN | REMOVED | RESTRICTED`, default `VISIBLE`, so existing rows are untouched). Both entities carry `@SQLRestriction("moderation_status NOT IN ('HIDDEN','REMOVED')")`, so hidden/removed content disappears from **every** JPA/JPQL read (feeds, explore, profile lists, comment lists, `findById`) with no per-endpoint changes. I checked social-service for native SQL that would bypass this: there is none. Admin reads use native SQL (`InternalAdminContentController`) so moderators still see hidden content.

**Decision vs. enforcement.** Same pattern as users: the decision, reason and history live in `admin_db.moderation_actions` (`CONTENT_HIDE/REMOVE/RESTRICT/RESTORE`, with the author as `user_id` so it shows in their history); the latest decision's state is pushed to social-service idempotently. Failure leaves the item in `content_dirty` and a 30 s scheduler retries; the API answers `APPLIED` or `PENDING_RETRY`.

**Evidence.** A full copy of the content is written to `content_evidence` **before** any hide/remove/restrict, and the action is cancelled if that copy cannot be saved. Nothing deletes the original row: "remove" is a reversible soft state.

**Behaviours (verified against the live mobile API):** hidden/removed post → treated exactly like a nonexistent post, gone from profile and explore lists; restore brings it back. *Restrict visibility* switches a post to close-friends and remembers the previous visibility/public flag so *restore* puts back exactly the original. Removing/restoring a comment adjusts the post's `comments_count`.

**Rules:** reason (≥3 chars) required for hide/remove/restrict/restore; "mark reviewed" takes an optional note. State checks return 409 (already hidden, restore of visible content, restrict of non-visible post); restrict is posts-only; `Idempotency-Key` replays return the original action. Every action is audited (`CONTENT_HIDDEN/REMOVED/RESTRICTED/RESTORED/REVIEWED`).

**Known gaps**
- Existing behaviour, unchanged: the app returns **500** (not 404) for a missing/hidden post. Worth fixing in social-service separately.
- Hide/remove does not yet notify the author, and does not retract notifications/push already sent for that content.
- Shares, saves, and poll/event posts are not specially handled; likes counters are left as-is.
- Removed-content evidence has no purge job yet; retention policy is not enforced.
- Presigned media URLs only work where social-service has AWS credentials (they were unavailable in my scratch environment, so image previews were verified only as raw keys).


## Chat moderation — privacy model, flow, gaps
**Reporting (chats-service, new).** `POST /messages/{messageId}/report` `{reason, details?}` (mobile JWT). Only a *participant* of the conversation can report (DIRECT: sender/receiver/member; GROUP: member); you cannot report your own or system messages; a duplicate returns the existing report. Table `message_reports` (created at startup, `CREATE TABLE IF NOT EXISTS`). **At report time the service captures an evidence snapshot**: the reported message + up to 5 preceding messages + (groups) member ids and roles. This is the only content moderators can ever see, and it survives later deletion/edit of the message.

**Ingestion.** admin-service pulls a *metadata-only* feed (`/internal/admin/chat-reports`: ids, conversation type/name, reason, the reporter's own description) into the normal `reports` table (`source=CHAT`, `target_type=MESSAGE`, numbers `CRP-xxxxxx`), so assign / notes / escalate / resolve / reject all work unchanged. `chat_report_meta` holds ids only. Message text is never copied into admin_db (verified: zero rows with a snapshot, zero text in audit or action tables).

**Access rules (enforced server-side, covered by `ChatPrivacyRulesTest`):**
1. No endpoint lists or searches conversations or messages; the chat list is a view over *reports*.
2. Evidence needs `chats.evidence.view` (ADMIN, SENIOR_MODERATOR, SUPER_ADMIN; **not** MODERATOR, SUPPORT, AUDITOR in the seeded matrix), a stated access reason (≥3 chars, header `X-Access-Reason`), and — for ranks below senior — being the report's assignee.
3. The access is audited **before** any content is fetched, in the same transaction: if the audit write fails, no content is returned. Audit rows hold ids and the reason only, never message text.
4. Responses are `Cache-Control: no-store`; the UI keeps evidence in component state only and drops it on hide, unmount, or after 5 minutes.
5. Removal must reference a report about that exact message.

**Removal.** Reuses delete-for-everyone semantics (content wiped, `MESSAGE_UPDATED/DELETED` pushed over WebSocket) but marks `deleted_by = 0` so only moderation can undo it; restore rewrites the original text from the report-time snapshot and never resurrects a message its sender deleted. Same push/retry/idempotency pattern as other content (`content_dirty`, `Idempotency-Key`, `APPLIED|PENDING_RETRY`). New resolve decision `MESSAGE_REMOVED` (needs `chats.evidence.view`).

**Not done / caveats**
- **The Flutter app has no "report message" UI yet** (not touched, per the brief). The backend endpoint is ready; until the app calls it, no chat reports exist.
- Restore broadcasts change `RESTORED`, which current clients may ignore until they refetch the conversation.
- Not built: group-level actions (restrict/suspend a group), attachment preview, report-specific "view more surrounding messages", and a retention/purge job for `message_reports` snapshots.
- "Restrict messaging / suspend / ban sender" use the Users module (link from the report page); a MODERATOR cannot do these and must escalate.
- Reporter-supplied description is shown in reports and may itself quote message text; treat it as untrusted user content.
- Only CHAT sources use a separate numbering; social reports are unchanged (5 social reports remained intact in tests).


## Stories & groups moderation
### Stories (social-service)
- `statuses.moderation_status` (`VISIBLE|REMOVED`) + `@SQLRestriction`: a removed story disappears from every JPA read (owner fetch returned 404 in testing); admins read through native SQL. The owner's own `is_deleted` flag is untouched, so "deleted by owner" and "removed by moderation" stay distinguishable. Only remove/restore/review exist for stories (no hide/restrict).
- **Story reports**: `POST /reports` now accepts `targetType: STORY` (existing, backward-compatible endpoint; the Flutter app does not offer it yet). Ingested like other social reports with an evidence snapshot (text, media key, type, expiry).
- **Evidence retention**: `StatusCleanupScheduler` hard-deletes stories 24 h after expiry. It now **skips stories that have a report** (verified with the real purge: unreported expired story deleted, both reported ones kept). Removal also copies the story into `content_evidence` first. Unreported expired stories are still purged by design.
- **DB migration needed**: if `reports` was created by Hibernate rather than `r1_reports.sql`, `target_type` is a native `ENUM('USER','POST','COMMENT')` and reporting a story fails with *Data truncated*. Run `backend/migrations/r2_story_reports.sql` (found and reproduced during testing). The entity now declares `VARCHAR(20)` so new databases are unaffected.

### Groups (chats-service)
- `conversations.moderation_status` (`ACTIVE|RESTRICTED|SUSPENDED`), enforced in `ConversationService.requirePermission` (the single gate for send/add-member): RESTRICTED → only owner/admins may send; SUSPENDED → nobody may send or add members (read-only). Moderation overrides the group's own settings. Verified live: member 403 / owner 200 when restricted; both 403 when suspended; both 200 after restore.
- Admin views are **metadata only**: info, owner, members and roles, banned members, pending join-request count, invite-link count, permissions, message *counts*. There is no endpoint that reads group messages; message evidence still requires a message report + the audited evidence flow. Group detail verified to contain no message text.
- **Group reports**: `POST /conversations/{id}/report` (members only; owner can't report own group). Snapshot is group metadata (name, description, owner, ≤50 member ids/roles) with no messages. Ingested as `GRP-xxxxxx` reports.
- Same decision/enforcement pattern as other content: `moderation_actions` (`GROUP_RESTRICT/SUSPEND/RESTORE`, owner as `user_id`), evidence copy first, push with retry, `Idempotency-Key`, 409 on invalid transitions, audit entries `GROUP_RESTRICTED/SUSPENDED/RESTORED`.

### Not done / gaps
- **No group deletion** (deliberately: destructive, no restore path) and no "remove group content"; remove individual messages through message reports.
- Suspension blocks sending and adding members, but not *joining via an existing invite link or approving join requests*; those paths are not gated yet.
- The Flutter app has no "report story" or "report group" UI; the backend endpoints are ready.
- Story media previews rely on social-service presigning (needs AWS credentials; not available in my scratch environment).
- Group `reportCount` counts reports about the group itself, not message reports (those are listed separately by report number).


## Appeals

**Intake (user side).** A suspended or banned user cannot hold a token, so `auth-service` exposes `POST /appeals`, `POST /appeals/list` and `POST /appeals/{id}/respond` (also under `/api/auth/appeals`). Each request carries the account's identifier (email or username) and password; auth-service verifies them, never issues a token, and forwards to admin-service `POST /api/admin/internal/appeals` with `X-Internal-Secret`. Only *failed* credential checks count toward the limit (8 per identifier+IP, 40 per IP, per 15 min); failures are generic (`401 Invalid credentials`, no account enumeration). Users can only reference their own actions (someone else's action returns 404).

**Rules (server-side, `AppealService`).** One open appeal per action; at most 2 appeals per action; 30-day window from the action's creation; already-reversed actions and restore actions cannot be appealed.

**State machine.** `PENDING → UNDER_REVIEW` (claim) `→ INFO_REQUESTED` (user replies → `UNDER_REVIEW`) `→ ESCALATED` `→` decision `APPROVED | PARTIALLY_APPROVED | REJECTED`. Optimistic locking via `version` (409 on stale).

**Decisions really take effect.** *Approve* reverses the action: restrictions via `UserModerationService.restore` (so the ban-needs-Admin rule still applies), posts/comments/stories via `ContentModerationService.act(RESTORE)`, warnings and already-ended restrictions are marked `REVERSED`. *Reduce* shortens an active, time-limited restriction (new end must be in the future and earlier than the current one). *Reject* changes nothing. After commit the new state is pushed to the owning service immediately (`enforcement: APPLIED | PENDING_RETRY`, the 30 s sweep retries). Verified live: after an approval the user could log in again at once.

**Authorization.** `appeals.review` for everything. You cannot decide an appeal against an action you issued (rank 100 may, audited); escalated appeals need rank 80+; other reviewers' claimed appeals are off limits below rank 60. Every transition writes an `appeal_events` row and an audit entry in the same transaction.

**Tables.** V7 migration: new columns on `user_appeals` plus `appeal_events`.

**Gaps.** Moderation actions on MESSAGE and GROUP targets cannot be approved from here yet (the API answers 409 and points to the module). Users are notified of the outcome (see "Notifying users"); they can also read it through `POST /appeals/list`. The Flutter app has no appeal screen. Appeal list/history for a banned user requires them to know their `actionId` (no notification delivers it yet). The `/internal/**` endpoints of admin-service are secret-guarded but the gateway's `/api/admin/**` route still forwards that path; add a gateway deny rule before production.


## Policies

**Model.** `policies` (stable key + status `DRAFT` never approved / `ACTIVE` / `ARCHIVED`) and `policy_revisions` (title, category, summary, full text, recommended action `NONE|WARN|RESTRICT|SUSPEND|REMOVE_CONTENT|BAN`, severity, change note, who wrote/decided). V8 migration.

**Maker/checker workflow.** `DRAFT → PENDING_APPROVAL → APPROVED` (becomes the policy in force; the previous one becomes `SUPERSEDED`) or `REJECTED`. A draft can be edited, discarded, or submitted (a change note is required); a pending revision can only be withdrawn to draft. Only one revision may be in progress per policy. The author cannot approve or reject their own revision (rank 100 may, audited). Archiving needs no revision in progress. Optimistic locking via `version` (409). Every transition is audited in the same transaction.

**Permissions.** `policies.manage` (propose, edit, submit): Admin, Senior Moderator, Super Admin. `policies.approve` (approve, reject, archive): Admin, Super Admin. `GET /policies/active` (what is currently in force) is readable by anyone with `policies.manage`, `reports.view` or `appeals.review`, so reviewers can read policy without being able to change it.

**Gaps.** Policies are reference material only: moderation actions and reports are not yet linked to a policy id, and there is no "applied policy" picker on report decisions. No diff view between revisions. Users do not see policy text anywhere.


## Moderation actions list

Read-only central record over `moderation_actions` (users, posts, comments, stories, groups, messages). `GET /moderation-actions` filters by free text (action/user/report/target id, report number, reason), status, action type, target type, issuer and created date range; `GET /moderation-actions/{id}` adds the linked report, appeals against the action, reversal details and other actions on the same target. Requires `reports.view`. Internal notes are only returned to rank 60+. Viewing a detail page writes a `MODERATION_ACTION_VIEWED` audit entry. Nothing here changes state; reversals happen in the owning module (users, content, groups) or through an appeal. Rows link to the owning page; messages have no page because private content is only reachable via a report's audited evidence.

**Gaps.** No CSV export, no filter by issuer in the UI (the API supports `issuedBy`), no aggregate statistics.


## Notifications and settings

**Notifications.** In-app only (`admin_notifications`, V9). Created in the same service call as the event, fanned out to every ACTIVE admin who holds the relevant permission and rank, minus the actor and anyone who muted that type: report assigned (to the assignee), report escalated (`reports.manage`, rank 60+), appeal submitted (`appeals.review`, rank 60+), appeal escalated (`appeals.review`, rank 80+), policy submitted (`policies.approve`), policy approved/rejected (to its author). Fan-out failures are logged and never break the action that caused them. Notifications carry only titles, ids and links, never message content. Every endpoint (`GET /notifications`, `/unread-count`, `POST /{id}/read`, `/read-all`, `GET/PUT /preferences/{type}`) is scoped to the signed-in admin; another admin's notification returns 404. The top bar bell polls the unread count every minute.

**Settings.** Four DB-backed settings, each with a fixed range, enforced where they are used and read live (no restart): `appeals.window_days` (30), `appeals.max_per_action` (2), `users.max_suspension_days` (365), `notifications.retention_days` (90; a scheduler deletes read notifications older than that, unread ones are kept). Only `settings.manage` (Super Admin) can view or change them; a change needs a reason and writes an audit entry with old and new value. Out-of-range values return 400, unknown keys 404, and setting the current value 409. Verified live: shrinking the appeal window to 14 days immediately rejected an appeal against a 20-day-old action.

**Gaps.** No e-mail/push delivery of admin notifications; no live push (polling only); users are notified of moderation decisions (see "Notifying users"). Settings are limited to those four; login rate limits, session lifetimes and similar security parameters are deliberately still configuration-only. There is no per-setting "reset to default" button.


## Dashboard analytics

`GET /dashboard/analytics?from=YYYY-MM-DD&to=YYYY-MM-DD` (`dashboard.view`; defaults to the last 30 days, at most 366, UTC days, inclusive; bad or reversed dates return 400). It is computed entirely from admin-service's own tables, so every figure is a real count: a zero-filled daily series (reports received/resolved, actions, appeals), breakdowns (reports by reason top 8, target and status; actions by type), KPIs (received, resolved, average time to resolve a report, actions taken, appeals submitted/decided, average appeal turnaround, share of decided appeals that were rejected) and a **backlog** block that is deliberately not range-bound (open reports, open high-priority, unassigned, oldest open report, open appeals). A per-reviewer output table (reports resolved, actions issued, appeals decided) is only returned to rank 60+. Restore actions are not counted as "actions taken".

`/dashboard/overview` keeps its all-time current totals and is now shown under a "Current totals" heading, because it does not respond to the date range. Its `highPriority` is now a real count of open reports with priority CRITICAL/HIGH (it was a hard-coded 0). The frontend draws the charts with Recharts using the theme's CSS variables (works in light and dark), with `aria-label` summaries on each chart.

Verified: with seeded data the API's received/resolved/actions/average-resolve/high-priority numbers matched direct SQL counts exactly, a 10-day range's KPI equalled the sum of its daily series, and a moderator did not receive the workload table.

**Gaps.** User-growth and content-volume trends are not charted: those counts live in the other services and have no time-series endpoints yet (the totals still come from them). No CSV export, no comparison with the previous period, no drill-down from a chart bar to the filtered list. Daily buckets are UTC, not the viewer's timezone.


## Global search

`GET /search?q=` (any signed-in admin; 2-100 characters, otherwise 400) backs the top-bar box and the `/search` page. Each group is searched only if the caller holds that module's permission: users (`users.view`, via the Users module so email/phone masking and PII rules are identical), reports and moderation actions (`reports.view`; restricted moderators see only unassigned or their own reports, same as the Reports module), appeals (`appeals.review`), policies (`policies.manage`), administrators (`admins.manage`), and, for numeric queries only, a lookup by id of posts, comments, stories and groups (their own moderation permissions). Up to 5 hits per group plus the real total. Numbers match IDs; `RPT-`/`CRP-`/`GRP-` numbers match exactly; text matches reasons, usernames, titles and names. `%` and `_` are matched literally.

**Honesty rules.** A group whose source service is down returns an `error` ("auth-service is unavailable") and the page says its results are missing, not empty. Private chat content is never searched; there is no free-text search over posts, comments or messages (only id lookup for public content).

**Audit.** Every search writes `SEARCH_PERFORMED` with the hit count. The query text is stored only when it is an id or report number; free text is replaced by "(text query, N chars)" because it may be an email or phone number.

Verified live: report-number and id lookups, text search across reports/actions/policies/admins, role scoping (a moderator did not get appeals, policies or admins groups), literal wildcards (0 hits), 400/401 cases, audit rows, and the unavailable-group behaviour with the other services stopped. **Users and content verified live too** (auth, social and chats services running with seeded rows): a text search found the user, an email search returned the full email for a Super Admin and `a***@example.com` for a moderator, and numeric lookups found the post, comment, story, group and user by id (a moderator without `groups.moderate` did not get the group). Two bugs surfaced and are fixed: single-digit ids were rejected by the 2-character minimum (a group with id 9 could not be found), and a story was titled "Storie #77". Numeric queries now skip the text-only groups (policies, administrators) so `9` does not match a policy called `harassment-9831`. Numbers still match report, action and appeal ids as well as user ids, so a number can legitimately return several groups.

**Gaps.** No free-text search over content or users' posts, no relevance ranking (newest first), no search-as-you-type or recent searches, no "see all" link from a group to a pre-filtered module list.


## Frontend resilience and the two remaining pages

**Blank page / dead Back button (fixed).** A story with no caption has `content = null`; the list's text helper called `.length` on it, React threw during render, and with no error boundary the whole app went blank. A crashed React tree cannot react to navigation, so the browser Back button looked dead. Fixes: the content type is now `string | null` (so TypeScript flags unsafe uses), the list shows "No caption"/"No text", and an `ErrorBoundary` wraps the page area inside the layout (sidebar and top bar stay alive, it resets itself on every route change) plus a last-resort one around the whole app. A real 404 page links back to the dashboard. Regression tests: boundary recovers after navigation; the list renders null captions for stories and image-only posts.

**Routing sweep.** With the Super Admin account every sidebar page and sample detail page (reports, users, posts, comments, stories, groups, actions, appeals, policies, search) rendered without errors; Back/Forward behaved correctly; an unknown address shows the 404 page.

**Administrators and Audit Logs pages (were still placeholders).** The sweep showed both menu items still pointed at a "Not implemented yet" placeholder although their backend endpoints existed. They are now built: Administrators (list, search, create, edit name/role, deactivate/reactivate with a mandatory reason; only roles below your own are offered, you cannot change yourself, accounts are never deleted) and Audit Logs (read-only; filter by exact action, target type, target id and date range; shows who, what, target, before to after, reason, IP and request id). `ModulePending` is no longer used by any menu item.


## Admin two-factor authentication (TOTP)

**What it is.** Standard TOTP (RFC 6238: HMAC-SHA1, 30 s, 6 digits), so it works with Google/Microsoft Authenticator, Authy, 1Password and similar. The implementation is checked against the RFC's published test vectors. V10 adds `admin_mfa` and `admin_mfa_recovery`.

**Sign-in.** Password correct and two-factor on: `POST /auth/login` returns `mfaRequired: true` and a 5-minute challenge token, with **no session and no cookie**. `POST /auth/mfa/verify {token, code}` accepts a current 6-digit code or a one-time recovery code and only then creates the session. The challenge token cannot authenticate any other request, and an access token cannot be used in its place (both verified).

**Protections.** The shared secret is stored encrypted (AES-GCM; key from `ADMIN_MFA_KEY`, or derived from `ADMIN_JWT_SECRET` if unset; set `ADMIN_MFA_KEY` in production so you can rotate the JWT secret without breaking enrolments). Recovery codes (8) are stored only as SHA-256 hashes and work once. A TOTP code can never be accepted twice (the last accepted time step is stored and updated atomically), one step of clock drift is allowed, and every verification is rate limited per account and per IP. Wrong codes are audited (`MFA_VERIFY_FAILED`).

**Self-service** (`/security` page, shield icon in the top bar): `GET /auth/mfa/status`, `POST /auth/mfa/setup` (secret + QR), `POST /auth/mfa/enable {code}` (shows recovery codes once), `POST /auth/mfa/recovery-codes {code}`, `POST /auth/mfa/disable {password, code}`. Nothing is enforced until the person proves they can produce a code.

**Making it mandatory.** New setting `security.require_mfa_min_rank` (0 = optional; e.g. 80 = Admin and above). People at or above that rank without two-factor can only reach `/auth/**`; every other call returns `403 MFA_SETUP_REQUIRED` and the UI sends them to the Security page. They cannot turn it off while the policy applies.

**Lost phone.** `POST /administrators/{id}/reset-mfa {reason}` (needs `admins.manage` and a strictly higher rank, never for yourself): switches it off, ends all of that person's sessions, audited as `MFA_RESET`. The Administrators page has a "Reset 2FA" action.

**Audit events.** `LOGIN_MFA_REQUIRED`, `MFA_ENABLED`, `MFA_DISABLED`, `MFA_RECOVERY_CODES_REGENERATED`, `MFA_RECOVERY_CODE_USED`, `MFA_VERIFY_FAILED`, `MFA_RESET`.

**Verified live (27 checks):** enrolment with wrong and right codes, password alone yields no session, challenge token useless as an access token, wrong/replayed/forged codes refused, recovery code works exactly once, role enforcement (blocked, then unblocked after enrolling, moderator unaffected, cannot disable while required), admin reset ends the target's sessions, secret not present in plain text in the database, and the real login screen with a code.

**Gaps.** No WebAuthn/passkeys or SMS (TOTP only). The limiter is in memory (see multi-instance note). Remembering a trusted device for N days is not offered: every sign-in asks for a code.


## Notifying users about moderation decisions

**What triggers a notice.** warning, suspension, ban, feature restrictions, account restriction, a restriction lifted, a timed suspension or restriction that ended on its own, post/comment/story hidden/removed/limited/restored, group restricted/suspended/restored (sent to the owner), and for appeals: more information requested, approved, partly approved, rejected.

**Where it shows up.** (1) *In-app + push:* admin-service calls social-service `POST /internal/admin/user-notifications`, which creates a normal notification of type `MODERATION` (no actor) in the user's list and sends an FCM push if the user has a device token. (2) *Email:* for events the person may be unable to see in the app (suspension, ban, account restriction, lifted/ended restrictions, appeal information request and outcomes) auth-service `POST /internal/admin/users/{id}/notify-email` sends a security-style email. Both endpoints are internal-secret protected and blocked at the gateway.

**Reliable by construction (outbox).** The notice is written to `user_notification_outbox` **in the same transaction as the decision**, so it exists only if the decision committed, and a notification problem can never fail a decision. A background sweep (every 20 s, plus an immediate attempt after commit) delivers it. Temporary failures retry with growing delays (30 s, 1 min, 2 min ... capped at 1 h, 8 attempts, then `FAILED`); permanent ones (user has no email, user not found) are marked `SKIPPED` and not retried. A unique key per (event, record, channel) means a repeat never double-notifies; a second request for information on the same appeal is a different notice and is delivered. The receiving service also ignores an identical recent notice, so a retry after a lost response does not create a duplicate.

**What the user reads.** Fixed templates plus text an admin wrote *for the user* (the "message for the user" field, an appeal decision or an information request). Internal reasons, internal notes, admin names, report details and reporter identity are never sent (a unit test fails if words like "report", "moderator" or "evidence" appear). Every message includes a reference number (`#<action id>`) and, where it applies, the end date and a reminder that they can appeal.

**Visibility for admins.** The action and appeal detail pages show a "Notice to the user" card: delivered, waiting (will retry), could not be sent, or gave up, with attempts and the last error.

**Verified live (22 checks):** suspension delivered in-app and by email with the admin's message and end date; no internal text leaked; warning in-app only; lift/hide/remove/restrict/group notices; two information requests on one appeal both delivered; appeal outcome with the reason; a user with no email: in-app delivered, email skipped; **social-service stopped: the decision still succeeded, the notice waited, then delivered exactly once after restart**. Bugs found by this: group names were lower-cased in the message (fixed, with a test).

**Gaps.** The Flutter app has no special screen for `MODERATION` notifications: it shows them as generic notifications (the text is complete, but there is no "appeal" button, and tapping does nothing). A suspended user cannot sign in to appeal, and there is still no in-app appeal screen, so today the email's reference number is the only handle (the appeal endpoint needs it). Email "delivered" means handed to the mail server (the mail send is asynchronous); bounces are not tracked. Message-removal notices to a chat sender are deliberately not sent (privacy). Messages are English only.

## Mobile app (Flutter) moderation screens
- **Notifications:** `MODERATION` notices render with a shield icon, bold title and the full text. A decision that can be appealed shows "Tap to appeal" and opens the appeal form with the reference pre-filled; "we need more information" notices open the reply form. The app reads the fixed wording from `UserNotice.java` (`lib/src/utils/moderation_notice.dart`, covered by `test/moderation_notice_test.dart`), so changing those templates means updating that parser.
- **Appeals:** `lib/src/screens/appeals/appeal_screen.dart` calls `POST /api/auth/appeals`, `/list`, `/{id}/respond` with the account's email/username and password per request (nothing stored). Reachable from a notice or from the login screen ("Account suspended or banned? Appeal").
- **Reporting:** report sheet now covers user, post, comment, story (`/social/reports`, `STORY`), group chat messages (`/social/messages/{id}/report`) and groups (`/social/conversations/{id}/report`, from Group info). 1:1 chat has no per-message menu yet, so only the user report is available there.
