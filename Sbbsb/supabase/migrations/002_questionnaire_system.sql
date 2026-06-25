-- =============================================================================
-- QUESTIONNAIRE SYSTEM — DATABASE MIGRATION
-- Tables: questionnaire_templates, questionnaire_triggers,
--         questionnaire_user_state, questionnaire_responses,
--         value_insights, questionnaire_analytics_summary
-- =============================================================================

-- ── Extensions ───────────────────────────────────────────────────────────────
create extension if not exists "uuid-ossp";

-- =============================================================================
-- TABLE: questionnaire_templates
-- Stores all questionnaire definitions. Questions stored as JSONB array.
-- =============================================================================
create table if not exists public.questionnaire_templates (
    id              uuid primary key default uuid_generate_v4(),
    title           text        not null,
    description     text,
    user_type       text        not null default 'all'
                    check (user_type in ('buyer','seller','new_user','returning','all')),
    trigger_type    text        not null,
    questions       jsonb       not null default '[]',
    is_active       boolean     not null default true,
    is_ab_test      boolean     not null default false,
    ab_variant      text,
    cooldown_days   int         not null default 30,
    created_by      uuid        references auth.users(id) on delete set null,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);

create index if not exists idx_qt_trigger_type on public.questionnaire_templates(trigger_type, user_type) where is_active = true;
create index if not exists idx_qt_user_type    on public.questionnaire_templates(user_type)               where is_active = true;

-- =============================================================================
-- TABLE: questionnaire_triggers
-- Rules engine rows — each row defines when a questionnaire fires.
-- =============================================================================
create table if not exists public.questionnaire_triggers (
    id                   uuid primary key default uuid_generate_v4(),
    questionnaire_id     uuid        not null references public.questionnaire_templates(id) on delete cascade,
    trigger_type         text        not null,
    user_type            text        not null default 'all',
    conditions           jsonb       not null default '{}',
    priority             smallint    not null default 5,
    is_active            boolean     not null default true,
    created_at           timestamptz not null default now()
);

create index if not exists idx_triggers_type on public.questionnaire_triggers(trigger_type, is_active);
create index if not exists idx_triggers_q    on public.questionnaire_triggers(questionnaire_id);

-- =============================================================================
-- TABLE: questionnaire_user_state
-- Per-user, per-questionnaire state tracking.
-- =============================================================================
create table if not exists public.questionnaire_user_state (
    id                   uuid primary key default uuid_generate_v4(),
    user_id              uuid        not null references auth.users(id) on delete cascade,
    questionnaire_id     uuid        not null references public.questionnaire_templates(id) on delete cascade,
    trigger_type         text        not null,
    status               text        not null default 'pending'
                         check (status in ('pending','shown','completed','dismissed','snoozed','expired')),
    shown_at             timestamptz,
    completed_at         timestamptz,
    dismissed_at         timestamptz,
    snoozed_until        timestamptz,
    snooze_count         smallint    not null default 0,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now(),
    unique (user_id, questionnaire_id)
);

create index if not exists idx_qus_user        on public.questionnaire_user_state(user_id, status);
create index if not exists idx_qus_pending     on public.questionnaire_user_state(status) where status in ('pending','shown','snoozed');
create index if not exists idx_qus_snooze      on public.questionnaire_user_state(snoozed_until) where status = 'snoozed';

-- =============================================================================
-- TABLE: questionnaire_responses
-- Individual question answers. One row per question per submission.
-- =============================================================================
create table if not exists public.questionnaire_responses (
    id                   uuid primary key default uuid_generate_v4(),
    user_id              uuid        not null references auth.users(id) on delete cascade,
    questionnaire_id     uuid        not null references public.questionnaire_templates(id) on delete cascade,
    question_id          text        not null,
    question_text        text        not null,
    question_type        text        not null,
    answer_text          text,
    answer_rating        smallint    check (answer_rating between 1 and 5),
    answer_choices       text[]      not null default '{}',
    answer_bool          boolean,
    comment              text,
    session_id           text,
    created_at           timestamptz not null default now()
);

create index if not exists idx_qr_questionnaire on public.questionnaire_responses(questionnaire_id, created_at desc);
create index if not exists idx_qr_user          on public.questionnaire_responses(user_id);
create index if not exists idx_qr_question      on public.questionnaire_responses(question_id);
create index if not exists idx_qr_rating        on public.questionnaire_responses(answer_rating) where answer_rating is not null;

-- =============================================================================
-- TABLE: value_insights
-- Aggregated analytics from questionnaire responses.
-- insight_type: product_improvement | trust_issue | marketplace_quality | seller_satisfaction | buyer_satisfaction
-- =============================================================================
create table if not exists public.value_insights (
    id                   uuid primary key default uuid_generate_v4(),
    insight_type         text        not null
                         check (insight_type in ('product_improvement','trust_issue','marketplace_quality','seller_satisfaction','buyer_satisfaction')),
    questionnaire_id     uuid        references public.questionnaire_templates(id) on delete set null,
    period               char(7),        -- YYYY-MM
    score                numeric(5,2) not null default 0 check (score between 0 and 100),
    response_count       int         not null default 0,
    avg_rating           numeric(4,2) not null default 0,
    top_complaints       text[]      not null default '{}',
    top_requests         text[]      not null default '{}',
    sentiment_positive   numeric(5,2) not null default 0,
    sentiment_negative   numeric(5,2) not null default 0,
    drop_off_rate        numeric(5,2) not null default 0,
    response_rate        numeric(5,2) not null default 0,
    raw_summary          jsonb       not null default '{}',
    created_at           timestamptz not null default now()
);

create index if not exists idx_vi_type   on public.value_insights(insight_type, created_at desc);
create index if not exists idx_vi_period on public.value_insights(period);

-- =============================================================================
-- TABLE: questionnaire_analytics_summary
-- Rolling stats per questionnaire (response rate, drop-off, avg rating).
-- =============================================================================
create table if not exists public.questionnaire_analytics_summary (
    id                   uuid primary key default uuid_generate_v4(),
    questionnaire_id     uuid        not null unique references public.questionnaire_templates(id) on delete cascade,
    total_shown          int         not null default 0,
    total_completed      int         not null default 0,
    total_dismissed      int         not null default 0,
    total_snoozed        int         not null default 0,
    response_rate        numeric(5,2) not null default 0,
    drop_off_rate        numeric(5,2) not null default 0,
    avg_rating           numeric(4,2) not null default 0,
    avg_completion_time_sec int,
    common_complaints    text[]      not null default '{}',
    feature_requests     text[]      not null default '{}',
    updated_at           timestamptz not null default now()
);

-- =============================================================================
-- ROW LEVEL SECURITY
-- =============================================================================

alter table public.questionnaire_templates         enable row level security;
alter table public.questionnaire_triggers          enable row level security;
alter table public.questionnaire_user_state        enable row level security;
alter table public.questionnaire_responses         enable row level security;
alter table public.value_insights                  enable row level security;
alter table public.questionnaire_analytics_summary enable row level security;

-- questionnaire_templates: all authenticated users can read active templates
create policy "Anyone can read active questionnaires"
    on public.questionnaire_templates for select
    using (is_active = true and auth.uid() is not null);

create policy "Service role full access to questionnaire_templates"
    on public.questionnaire_templates for all
    using (auth.role() = 'service_role');

-- questionnaire_triggers: read-only for users
create policy "Anyone can read active triggers"
    on public.questionnaire_triggers for select
    using (is_active = true and auth.uid() is not null);

create policy "Service role full access to questionnaire_triggers"
    on public.questionnaire_triggers for all
    using (auth.role() = 'service_role');

-- questionnaire_user_state: users can CRUD their own state
create policy "Users manage own questionnaire state"
    on public.questionnaire_user_state for all
    using (auth.uid() = user_id);

create policy "Service role full access to questionnaire_user_state"
    on public.questionnaire_user_state for all
    using (auth.role() = 'service_role');

-- questionnaire_responses: users can insert and read their own
create policy "Users insert own responses"
    on public.questionnaire_responses for insert
    with check (auth.uid() = user_id);

create policy "Users read own responses"
    on public.questionnaire_responses for select
    using (auth.uid() = user_id);

create policy "Service role full access to questionnaire_responses"
    on public.questionnaire_responses for all
    using (auth.role() = 'service_role');

-- value_insights: authenticated users can read
create policy "Authenticated users read value insights"
    on public.value_insights for select
    using (auth.uid() is not null);

create policy "Service role full access to value_insights"
    on public.value_insights for all
    using (auth.role() = 'service_role');

-- analytics summary: authenticated users read
create policy "Authenticated users read analytics summary"
    on public.questionnaire_analytics_summary for select
    using (auth.uid() is not null);

create policy "Service role full access to analytics summary"
    on public.questionnaire_analytics_summary for all
    using (auth.role() = 'service_role');

-- =============================================================================
-- TRIGGERS
-- =============================================================================

-- Auto-update updated_at
create or replace function public.update_questionnaire_updated_at()
returns trigger language plpgsql as $$
begin new.updated_at = now(); return new; end;
$$;

create trigger qt_updated_at
    before update on public.questionnaire_templates
    for each row execute function public.update_questionnaire_updated_at();

create trigger qus_updated_at
    before update on public.questionnaire_user_state
    for each row execute function public.update_questionnaire_updated_at();

-- Auto-update analytics summary when a user state changes to completed/dismissed/snoozed
create or replace function public.sync_questionnaire_analytics()
returns trigger language plpgsql security definer as $$
declare
    v_shown     int; v_completed int; v_dismissed int; v_snoozed int;
    v_avg       numeric(4,2);
begin
    select
        count(*) filter (where status in ('shown','completed','dismissed','snoozed')),
        count(*) filter (where status = 'completed'),
        count(*) filter (where status = 'dismissed'),
        count(*) filter (where status = 'snoozed')
    into v_shown, v_completed, v_dismissed, v_snoozed
    from public.questionnaire_user_state
    where questionnaire_id = new.questionnaire_id;

    select coalesce(avg(answer_rating), 0)
    into v_avg
    from public.questionnaire_responses
    where questionnaire_id = new.questionnaire_id and answer_rating is not null;

    insert into public.questionnaire_analytics_summary
        (questionnaire_id, total_shown, total_completed, total_dismissed, total_snoozed,
         response_rate, drop_off_rate, avg_rating, updated_at)
    values (
        new.questionnaire_id, v_shown, v_completed, v_dismissed, v_snoozed,
        case when v_shown > 0 then round((v_completed::numeric / v_shown) * 100, 2) else 0 end,
        case when v_shown > 0 then round(((v_dismissed + v_snoozed)::numeric / v_shown) * 100, 2) else 0 end,
        v_avg,
        now()
    )
    on conflict (questionnaire_id) do update set
        total_shown      = excluded.total_shown,
        total_completed  = excluded.total_completed,
        total_dismissed  = excluded.total_dismissed,
        total_snoozed    = excluded.total_snoozed,
        response_rate    = excluded.response_rate,
        drop_off_rate    = excluded.drop_off_rate,
        avg_rating       = excluded.avg_rating,
        updated_at       = now();

    return new;
end;
$$;

create trigger sync_analytics_on_state_change
    after insert or update on public.questionnaire_user_state
    for each row
    when (new.status in ('completed','dismissed','snoozed','shown'))
    execute function public.sync_questionnaire_analytics();

-- =============================================================================
-- SEED: Default questionnaire templates
-- =============================================================================

insert into public.questionnaire_templates
    (title, description, user_type, trigger_type, questions, cooldown_days)
values
(
    'Welcome to Sellora!',
    'Help us personalise your experience',
    'new_user',
    'days_usage_7',
    '[
      {"id":"n1","text":"What brings you to Sellora?","question_type":"multiple_choice","options":["Buying products","Selling products","Both","Just browsing"],"is_required":true,"order":1},
      {"id":"n2","text":"How did you hear about Sellora?","question_type":"multiple_choice","options":["Social media","Friend/family","Search engine","Advertisement","Other"],"order":2},
      {"id":"n3","text":"How easy was it to get started?","question_type":"rating_scale","is_required":true,"order":3},
      {"id":"n4","text":"What could we improve about onboarding?","question_type":"text_input","order":4}
    ]',
    90
),
(
    'Quick Seller Check-In',
    'Help us improve Sellora for sellers',
    'seller',
    'first_listing',
    '[
      {"id":"s1","text":"How easy was it to list your first product?","question_type":"rating_scale","is_required":true,"order":1},
      {"id":"s2","text":"Did you experience any issues with the listing process?","question_type":"yes_no","has_comment":true,"order":2},
      {"id":"s3","text":"Is our content moderation fair?","question_type":"multiple_choice","options":["Too strict","About right","Not strict enough","I have not been flagged"],"is_required":true,"order":3},
      {"id":"s4","text":"What features are missing for sellers?","question_type":"text_input","order":4},
      {"id":"s5","text":"How likely are you to recommend Sellora to other sellers?","question_type":"rating_scale","is_required":true,"order":5},
      {"id":"s6","text":"Any other feedback?","question_type":"comment_box","order":6}
    ]',
    30
),
(
    'How Was Your Purchase?',
    'Quick feedback on your buying experience',
    'buyer',
    'first_purchase',
    '[
      {"id":"b1","text":"How easy was it to find what you were looking for?","question_type":"rating_scale","is_required":true,"order":1},
      {"id":"b2","text":"Did you trust the seller you purchased from?","question_type":"yes_no","is_required":true,"order":2},
      {"id":"b3","text":"Was the messaging system helpful?","question_type":"rating_scale","order":3},
      {"id":"b4","text":"Did you encounter any scams or suspicious behaviour?","question_type":"yes_no","has_comment":true,"order":4},
      {"id":"b5","text":"What can we improve for buyers?","question_type":"text_input","order":5},
      {"id":"b6","text":"Overall, how satisfied are you with Sellora?","question_type":"rating_scale","is_required":true,"order":6}
    ]',
    30
),
(
    '30-Day Check-In',
    'How has your Sellora experience been?',
    'all',
    'days_usage_30',
    '[
      {"id":"r1","text":"How satisfied are you with Sellora overall?","question_type":"rating_scale","is_required":true,"order":1},
      {"id":"r2","text":"How often do you use Sellora per week?","question_type":"multiple_choice","options":["Daily","3-5 times","1-2 times","Less often"],"order":2},
      {"id":"r3","text":"Have you encountered any trust or safety issues?","question_type":"yes_no","has_comment":true,"order":3},
      {"id":"r4","text":"What is the top feature you would love to see added?","question_type":"text_input","order":4},
      {"id":"r5","text":"Would you recommend Sellora to a friend?","question_type":"yes_no","is_required":true,"order":5}
    ]',
    60
)
on conflict do nothing;

-- Realtime for user state (so mobile app can react to admin-triggered surveys)
alter publication supabase_realtime add table public.questionnaire_user_state;
