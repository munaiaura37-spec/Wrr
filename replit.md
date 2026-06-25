# Sellora — Advanced Trust, Safety & Behavior Engine

A Kotlin/Android marketplace app (Sellora) with a complete platform-wide Trust & Safety Engine and User Experience Questionnaire System built on top. Monitors feeds, behavior, devices, and content to protect buyers and sellers; collects lifecycle feedback to drive product improvement.

## Run & Operate

- Android project lives in `Sbbsb/` — open in Android Studio to build & run
- `pnpm --filter @workspace/api-server run dev` — run the API server (port 5000)
- `pnpm run typecheck` — full typecheck across all packages
- `pnpm --filter @workspace/db run push` — push DB schema changes (dev only)
- Required env: `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`, `GROQ_API_KEY`

## Stack

- Kotlin/Android — Jetpack Compose, OkHttp, Moshi
- Supabase — PostgreSQL, Edge Functions (Deno/TypeScript), Realtime, RLS
- Groq AI — llama-3.1-8b-instant for AI moderation layer
- pnpm workspaces, Node.js 24, TypeScript 5.9

## Where things live

```
Sbbsb/
  app/src/main/java/com/example/
    trust/
      TrustSafetyEngine.kt              ← Main orchestrator (single entry point)
      models/TrustModels.kt             ← All risk score types & data classes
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
      models/QuestionnaireModels.kt     ← All Q models, triggers, insights, UI state
      QuestionnaireEngine.kt            ← Smart trigger evaluation, snooze, session tracking
      QuestionnaireRepository.kt        ← Supabase REST calls for all questionnaire tables
      QuestionnaireViewModel.kt         ← State, answer recording, submit, snooze
      ui/QuestionnaireScreen.kt         ← Full-screen modal, rating/yes-no/multi-choice widgets, banner
    data/repository/TrustSafetyRepository.kt
    viewmodel/TrustSafetyViewModel.kt
    ui/screens/TrustSafetyScreens.kt      ← User-facing trust screens
    ui/screens/AdminModerationDashboard.kt ← Admin panel
  supabase/
    migrations/
      001_trust_safety_engine.sql       ← 10 trust tables + RLS + triggers + Realtime
      002_questionnaire_system.sql      ← 6 questionnaire tables + RLS + seed templates
    functions/
      trust-engine/       ← Full trust score recalculation
      product-moderation/ ← 30-60s product moderation pipeline
      device-risk/        ← Device fingerprinting + impossible travel
      login-risk/         ← Brute force, stuffing, sharing detection
      review-moderation/  ← Fake/spam review detection
      groq-moderation/    ← Groq AI proxy (keeps API key server-side)
      questionnaire-trigger/   ← Smart trigger evaluation (server-side)
      questionnaire-analytics/ ← Response aggregation → value insights
```

## Architecture decisions

- **All risk scores 0-100.** `trust_score` is inverted (100 = safest). All other `*_risk_score` fields are 0 = safe, 100 = critical.
- **Product moderation is hybrid**: rule-based scan (60% weight) + Groq AI (40% weight). Products saved as `pending_review` and hidden from marketplace until pipeline completes (~30-60s).
- **Groq API key never goes to the client.** The mobile app calls the `groq-moderation` Supabase Edge Function, which proxies to Groq server-side.
- **Seller cooldown ladder (unverified):** #1 instant, #2 2h, #3 5h, #4+ 8h. Verified/Trusted/Top sellers get progressively reduced cooldowns.
- **Trust levels 1-4** (New → Verified → Trusted → Top). Each unlocks faster approvals, higher visibility, reduced cooldowns.
- **Impossible travel detection:** speed > 800 km/h between country changes = flagged.
- **Feed Monitor** is a SharedFlow-based event bus that aggregates all moderation signals platform-wide.
- **RLS policies:** Users can only read their own trust data. Service role has full access. Admins operate through Edge Functions using service role.
- **Questionnaire cooldown:** one questionnaire per trigger window; max 3 snoozes; global cooldown from last completed; never shown during checkout, chat, or active transaction.
- **Value insights:** aggregated server-side into seller_satisfaction, buyer_satisfaction, marketplace_quality, trust_issue, product_improvement scores per month.

## Product

- **Trust Dashboard** — sellers/buyers see their 7-dimensional risk score breakdown, device history, listing history, and appeals
- **Product Moderation Pipeline** — every new listing goes through keyword scan → obfuscation detection → posting behavior analysis → AI review → decision within 60 seconds
- **Seller Feedback** — rejected listings show reason, rule violated, suggested fixes, and appeal option
- **Admin Moderation Dashboard** — queue management, appeal resolution, decision history, live stats
- **Device Behavior Analysis** — emulator, root, VPN, impossible travel, multi-account detection
- **Login Risk Analysis** — brute force, credential stuffing, new device/location, account sharing
- **Review Moderation** — fake review, spam, harassment, reviewer authenticity scoring
- **Questionnaire System** — lifecycle-triggered surveys (7/30/90 day, first purchase, first sale, first listing, milestones); full-screen modal with progress bar; rating/yes-no/multiple-choice/text/comment question types; snooze (1d/3d/7d); A/B testing support; never interrupts transactions
- **Value Insight Engine** — aggregates survey responses into satisfaction scores, complaint themes, and feature request lists per month

## User preferences

_Populate as you build._

## Gotchas

- Run migrations in order: `001_trust_safety_engine.sql` then `002_questionnaire_system.sql` before deploying edge functions
- Set `GROQ_API_KEY` as a Supabase secret (`supabase secrets set GROQ_API_KEY=...`), not in `.env`
- `TrustSafetyRepository.parseList()` and `QuestionnaireRepository.parseList()` use simplified parsers — in production use Moshi type tokens for proper generic list deserialization
- Realtime is enabled on `moderation_queue`, `moderation_appeals`, `trust_scores`, `seller_trust_levels`, `questionnaire_user_state`
- `QuestionnaireEngine.enterProtectedContext()` / `exitProtectedContext()` must be called at checkout, chat, and transaction screens to suppress questionnaire prompts
- Seed questionnaire templates are inserted by `002_questionnaire_system.sql` — do not re-run that section without `on conflict do nothing`

## Pointers

- See the `pnpm-workspace` skill for workspace structure, TypeScript setup, and package details
- Trust engine entry point: `TrustSafetyEngine.kt` — start here to understand the full system
- Questionnaire engine entry point: `QuestionnaireEngine.kt` → `QuestionnaireViewModel.checkForPendingQuestionnaire()`
- DB schema source of truth: `Sbbsb/supabase/migrations/`
- To show the questionnaire in any Compose screen: `QuestionnaireModal(viewModel = questionnaireViewModel)`
