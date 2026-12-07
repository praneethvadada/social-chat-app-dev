# Social Media and Real-time Communication Platform

A full-featured social media and messaging platform built end to end: a Flutter mobile app, a React admin console and a Spring Boot microservices backend.

## Highlights

- **Flutter mobile app** with 53 screens: feed, posts, comments, status updates, profiles, follow requests, close friends, blocking, groups and search
- **Real-time chat** (1:1 and group) over WebSockets (STOMP)
- **Voice and video calls** with Agora RTC, including call history
- **Push notifications** with Firebase Cloud Messaging
- **Secure on-device data** with an encrypted local database (SQLCipher) and secure token storage
- **5 Spring Boot microservices** with about 300 REST endpoints over a 70-table MySQL schema
- **Trust and Safety admin console** for user management, content moderation, reports, appeals, policies and audit logs

## Architecture

```
Flutter app / React admin
          |
     API gateway (JWT auth)
          |
  +-------+--------+-----------+-----------+
  |       |        |           |           |
 auth   social   chats       admin      (shared)
service service  service    service   MySQL, Redis, S3
```

## Tech stack

| Layer | Technologies |
| --- | --- |
| Mobile | Flutter, Dart, Riverpod, Provider, go_router, STOMP WebSockets, Agora RTC, Firebase Cloud Messaging, SQLCipher |
| Admin web | React 19, TypeScript, Vite, Redux Toolkit, TanStack Table, Tailwind CSS, Recharts |
| Backend | Java, Spring Boot, Spring Cloud, JWT, WebSockets |
| Data | MySQL, Redis, Flyway migrations, AWS S3 |
| DevOps | AWS EC2, GitHub Actions CI, 26 backend test suites |

## Repository structure

```
social-media-mobile/   Flutter app
social-media-admin/    React admin console
backend/               Spring Boot microservices (api-gateway, auth-service, social-service, social-chats-service, admin-service)
```

## Running locally

```bash
# Mobile app
cd social-media-mobile
flutter pub get
flutter run

# Admin console
cd social-media-admin/frontend
npm install
npm run dev
```

Each backend service is a Spring Boot application under `backend/` and needs a MySQL database and the environment variables described in the docs in that folder.

## Author

**Praneeth Vadada**: [LinkedIn](https://www.linkedin.com/in/praneethvadada/) | [GitHub](https://github.com/praneethvadada)
