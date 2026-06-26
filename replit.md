# Sellora — Advanced Trust, Safety & Behavior Engine

A Kotlin/Android marketplace app (Sellora) with a complete platform-wide Trust & Safety Engine, User Experience Questionnaire System, Notification Center, Activity Timeline, Account Health Dashboard, Data Export & Account Deletion (GDPR), and Feature Flags / Remote Config.

## Run & Operate

- Android project lives in `Sbbsb/` — open in Android Studio to build & run
- `pnpm --filter @workspace/api-server run dev` — run the API server (port 5000)
- `pnpm run typecheck` — full typecheck across all packages
- `pnpm --filter @workspace/db run push` — push DB schema changes (dev only)
- Required env: `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`, `GROQ_API_KEY`
- Required Supabase secrets: `GROQ_API_KEY`, `FCM_SERVER_KEY`

## Stack

- Kotlin/Android — Jetpack Compose, OkHttp, Moshi
- Supabase — PostgreSQL, Edge Functions (Deno/TypeScript), Realtime, RLS
- Groq AI — llama-3.1-8b-instant for AI moderation layer
- FCM — Firebase Cloud Messaging for push notifications
- pnpm workspaces, Node.js 24, TypeScript 5.9

## Where things live

```
Sbbsb/
  app/src/main/java/com/example/
    security/
      SecurityConfig.kt               ← Central constants (limits, allowlists, patterns, pins)
      ImageSecurityProcessor.kt       ← EXIF/GPS strip, magic-byte MIME, re-encode, SHA-256, dHash
      FileSecurityValidator.kt        ← Extension/MIME/size/quota validation, XSS/SQLi sanitization
      ApiSecurityManager.kt           ← Cert pinning, HMAC signing, nonce, HTTPS-only, rate limiter
      TokenManager.kt                 ← JWT + refresh token rotation, EncryptedSharedPreferences
    trust/
      TrustSafetyEngine.kt              ← Main orchestrator
      models/TrustModels.kt
      device/DeviceBehaviorAnalyzer.kt
      login/LoginBehaviorAnalyzer.kt
      signup/SignupBehaviorAnalyzer.kt
      posting/PostingBehaviorAnalyzer.kt
      product/ProductModerationPipeline.kt
      review/ReviewModerationEngine.kt
      seller/SellerCooldownManager.kt
      feed/FeedMonitor.kt
      ai/GroqModerationClient.kt
    questionnaire/
      models/QuestionnaireModels.kt
      QuestionnaireEngine.kt
      QuestionnaireRepository.kt
      QuestionnaireViewModel.kt
      ui/QuestionnaireScreen.kt
    notifications/
      models/NotificationModels.kt     ← Notification types, groups, filter enums
      NotificationRepository.kt        ← Supabase REST + push token management
      NotificationViewModel.kt         ← Load, filter, mark-read, preferences
      ui/NotificationCenterScreen.kt   ← Full center with filters, grouping, unread badge
    timeline/
      models/TimelineModels.kt         ← Event types, day-grouping, filter enums
      TimelineRepository.kt            ← Supabase REST + log helpers
      ui/ActivityTimelineScreen.kt     ← Vertical timeline, sticky day headers
    health/
      models/HealthModels.kt           ← Snapshot, trend, warnings, band
      AccountHealthRepository.kt       ← Supabase REST for all health data
      AccountHealthViewModel.kt        ← Parallel load, trend computation
      ui/AccountHealthScreen.kt        ← Health score hero, weekly stats, history
    privacy/
      PrivacyRepository.kt             ← Export + deletion via edge functions
      PrivacyViewModel.kt              ← Export state, deletion two-step flow
      ui/DataPrivacyScreen.kt          ← GDPR export, 30-day deletion with dialogs
    remoteconfig/
      FeatureFlagModels.kt             ← FeatureFlag, UserFeatureFlag, FeatureKeys
      FeatureFlagManager.kt            ← Fetch, cache (SharedPrefs), evaluate
      FeatureFlagScreen.kt             ← Debug panel (only when flags_debug_ui=true)
    data/repository/TrustSafetyRepository.kt
    viewmodel/TrustSafetyViewModel.kt
    ui/screens/TrustSafetyScreens.kt
  supabase/
    migrations/
      001_trust_safety_engine.sql      ← 10 trust tables
      002_questionnaire_system.sql     ← 6 questionnaire tables + seed templates
      003_user_features.sql            ← 8 user feature tables (notifications, timeline, health, flags, export, deletion)
    functions/
      trust-engine/
      product-moderation/
      device-risk/
      login-risk/
      review-moderation/
      groq-moderation/
      questionnaire-trigger/
      questionnaire-analytics/
      push-notification/               ← FCM push + notification insert + timeline auto-log
      data-export/                     ← GDPR data bundle (JSON zip)
      account-deletion/                ← 30-day grace period, execute, cancel
      feature-flags/                   ← Admin mutations; evaluate flags per user
      activity-logger/                 ← Event log, bulk log, admin_action bridge, weekly health cron
```

## Architecture decisions

- **All risk scores 0-100.** `trust_score` inverted (100 = safest). All other `*_risk_score` = 0 safe → 100 critical.
- **No admin panel in app.** Admin uses a separate website that calls edge functions. Every admin action triggers a notification + timeline event on the user's side.
- **Admin action bridge:** POST to `activity-logger` with `action: "admin_action"` → inserts timeline event + notification automatically.
- **Push notifications:** FCM v1. Store push token via `NotificationRepository.updatePushToken()`. Edge function `push-notification` reads token from `notification_preferences`.
- **Notification center never shows "messages" type.** All 16 notification types are listed in `NotificationModels.kt` — messages are not in scope.
- **Unread count badge:** `NotificationViewModel.state.unreadCount`. Surface `UnreadBadge(count)` anywhere in the nav bar.
- **Activity timeline auto-logged:** DB trigger fires on every notification insert for significant types. Additional events logged explicitly via `TimelineRepository.log*()` helpers or `activity-logger` edge function.
- **Feature flags evaluated client-side** using `FeatureFlagManager` after fetching from Supabase. Admin changes propagate on next app launch. Deterministic rollout via `userId.hashCode() % 100`.
- **Data export:** edge function gathers all user data, returns JSON. In production upload to Supabase Storage and return a signed URL (see TODO comment in function).
- **Account deletion:** 30-day grace period. Step 1: user submits reason. Step 2: final confirmation dialog. Step 3: edge function schedules deletion & deactivates listings. Cron calls `execute` after grace period.
- **Account health snapshots:** generated weekly by `activity-logger` cron (`action: "cron_weekly_snapshots"`). Health score = trust_score adjusted by warnings, verification, activity.
- **Questionnaire cooldown:** max 3 snoozes; never shown during checkout/chat/transaction. Call `QuestionnaireEngine.enterProtectedContext()`.
- **RLS:** Users can only read their own data. Service role has full access. Feature flags are readable by all authenticated users.
- **Groq API key & FCM_SERVER_KEY never go to the client.** Both are Supabase secrets.

## Product features

- **Notification Center** — followers, warnings, reviews, listing decisions, appeals, trust updates, milestones, system alerts. No messages. Push notifications via FCM. Unread count badge, grouped display, per-type filters, swipe-to-delete, preferences sheet.
- **Activity Timeline** — vertical timeline grouped by day; all key events: listing created, price changed, review received, account verified, moderation decisions, admin actions. Filter by category.
- **Account Health Dashboard** — health score 0-100 with band (Excellent/Good/Fair/At Risk/Critical); weekly stats (listings, sales, revenue, reviews, rating, warnings); verification status card; active warnings; moderation history; recommendations; 8-week trend.
- **Data Export (GDPR)** — one-click export, 24-hour rate limit, JSON bundle of all user data, download URL with 7-day expiry, notification when ready.
- **Account Deletion (GDPR)** — two-step (reason → final confirm); 30-day grace period; cancel any time; active listings deactivated immediately; auth user anonymised on execute.
- **Feature Flags / Remote Config** — admin controls flags via separate website or Supabase Table Editor; `FeatureFlagManager` fetches + caches at startup; rollout % + user type + trust level targeting + per-user overrides; debug panel for internal testers.
- **Trust & Safety Engine** — 7-dimensional risk scoring, product moderation pipeline, seller cooldown ladder, feed monitor, Groq AI layer.
- **Questionnaire System** — lifecycle surveys, full-screen modal, smart trigger evaluation, value insight aggregation.

## Admin dashboard (separate website)

The admin panel is a **separate website** (not in this app). It communicates with Sellora via edge functions:

| Admin Action | Edge function call |
|---|---|
| Approve/reject listing | `product-moderation` or direct DB + `activity-logger` admin_action |
| Issue warning | `activity-logger` `admin_action` with `action_type: "issue_warning"` |
| Suspend account | `activity-logger` `admin_action` with `action_type: "suspend_account"` |
| Verify seller | `activity-logger` `admin_action` with `action_type: "verify_seller"` |
| Toggle feature flag | `feature-flags` `toggle` |
| Set rollout % | `feature-flags` `set_rollout` |
| Override flag for user | `feature-flags` `override_user` |
| Resolve appeal | `trust-engine` + `activity-logger` `admin_action` |

Every admin action automatically produces a notification + timeline entry for the affected user.

## Gotchas

- Run migrations in order: 001 → 002 → 003 before deploying edge functions
- `FCM_SERVER_KEY` must be a Supabase secret (`supabase secrets set FCM_SERVER_KEY=...`)
- `GROQ_API_KEY` must be a Supabase secret — never in `.env`
- `FeatureFlagManager.fetchAndCache()` must be called at app startup (in Application class or MainActivity)
- Call `QuestionnaireEngine.enterProtectedContext()` / `exitProtectedContext()` at checkout, chat, and transaction screens
- `parseList()` helpers use simplified parsers — in production use Moshi type tokens
- Realtime enabled on: `moderation_queue`, `moderation_appeals`, `trust_scores`, `seller_trust_levels`, `questionnaire_user_state`, `notifications`, `feature_flags`
- Data export edge function uses data-URL encoding for now; replace with Supabase Storage signed URL in production
- Account deletion `execute` should be called by a scheduled cron (pg_cron or external scheduler) daily

## User preferences

_Populate as you build._

## Pointers

- Trust engine entry point: `TrustSafetyEngine.kt`
- Questionnaire entry point: `QuestionnaireEngine.kt` → `QuestionnaireViewModel.checkForPendingQuestionnaire()`
- Notification entry point: `NotificationViewModel.load(userId)`
- Health entry point: `AccountHealthViewModel.load(userId)`
- Feature flags entry point: `FeatureFlagManager.fetchAndCache(userId, userType, trustLevel)`
- Admin → user impact: `POST activity-logger` with `action: "admin_action"` — this is the single bridge
- DB schema source of truth: `Sbbsb/supabase/migrations/`
