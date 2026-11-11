# Production configuration and secrets

What changed, what you must set, and what you must rotate before deploying. Companion files: `backend/deploy/env/*.env.example`
(one template per service), `backend/migrations/r3_*.sql` (schema changes).

## What changed in the code
- **No secrets in `application.properties` any more** (auth, social, chats, gateway). `jwt.secret`, `internal.service.secret` and the DB password come from
  environment variables. **`INTERNAL_SERVICE_SECRET` and `JWT_SECRET` are now required: a service refuses to start without them**
  (verified by running the real jar: `Could not resolve placeholder 'INTERNAL_SERVICE_SECRET'`).
  Your current server env files on EC2 do **not** set `INTERNAL_SERVICE_SECRET`, so add it to every service's env file before deploying.
- **Local development is unchanged:** each service has a gitignored `src/main/resources/application-local.properties` holding the old dev values; Spring loads it
  automatically.
- **That local file is excluded from every jar** (`maven-jar-plugin` in `backend/pom.xml`; verified, 0 matches in all five jars). Before this, a jar built on a
  developer machine would have carried dev secrets inside it and used them whenever an env variable was missing.
- Log levels default to `INFO` (Spring Security `WARN`), overridable with `LOG_LEVEL`, `SECURITY_LOG_LEVEL`, `WEB_LOG_LEVEL`, `GATEWAY_LOG_LEVEL`. DEBUG moved to the
  local profile.
- The auth service no longer defines a fixed `admin` / `admin123` Spring Security user.
- The gateway returns 404 for any path with an `/internal` segment (also encoded or double-encoded forms).
- Code that printed private message text, authorization headers, full session tokens or OTP codes to the console/logs was changed (OTP printing is now an opt-in dev
  setting, `app.dev.log-otp=true`, set only in the local profile).

## Variables to set
| Service | Required |
|---|---|
| all four old services + gateway | `JWT_SECRET` (identical everywhere), `INTERNAL_SERVICE_SECRET` (identical in auth, social, chats, admin), DB settings via `SPRING_DATASOURCE_*` |
| auth-service | also `ADMIN_SERVICE_URL`, `MAIL_PASSWORD`, `TWILIO_AUTH_TOKEN` if used |
| social / chats | `FIREBASE_KEY_PATH` (see below) |
| admin-service | `ADMIN_JWT_SECRET` (different from `JWT_SECRET`), `ADMIN_MFA_KEY`, `ADMIN_DB_*`, `ADMIN_ALLOWED_ORIGINS`, `ADMIN_COOKIE_SECURE=true`, service URLs, `ADMIN_BOOTSTRAP_*` for the first start only |

Generate secrets with `openssl rand -hex 32`. Production should run `SPRING_JPA_HIBERNATE_DDL_AUTO=validate` after applying the SQL in `backend/migrations`.

## Rotate these (they were committed to git and must be treated as exposed)
Rotating is something only you can do; the repository history still contains the old values until it is rewritten.
1. **Firebase service account key** (`backend/social-service/src/main/resources/serviceAccountKey.json` is tracked). Create a new key in the Firebase console, delete the old
   one, store the new file outside the repo/jar and point `FIREBASE_KEY_PATH` at it. Only then remove the file from the jar/classpath: the code currently falls back to the
   classpath copy, so removing it before `FIREBASE_KEY_PATH` is set would break push notifications.
2. **The RDS database password and username** in the tracked `backend/*-env*.txt` files (and the old `Nani123@` in the properties files' git history).
3. **`JWT_SECRET`**: rotating signs every mobile user out once. Plan for that.
4. **`INTERNAL_SERVICE_SECRET`** (was a fixed value in the properties files).
5. **Agora app certificate** and any other keys inside those env text files.
6. Untrack the leaked files so they stop being committed again: `backend/*-env*.txt`, `backend/**/serviceAccountKey.json` (the new `.gitignore` entries only stop *new*
   files, not ones git already tracks) and consider purging history (for example with `git filter-repo`) once the secrets are rotated.

## Known leftovers
- Many `System.out.println` debug lines remain in the older services (276 in total). I removed the ones that printed private message text, authorization headers, session
  tokens and OTP codes; the rest print ids and error messages only. Moving them to a logger is a worthwhile cleanup, not a blocker.
- Email addresses appear in OTP-related log lines (auth-service). They are PII; mask them if your policy requires.
