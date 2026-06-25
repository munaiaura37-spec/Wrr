-- =============================================================================
-- TRUST & SAFETY ENGINE — DATABASE MIGRATION
-- All tables, indexes, RLS policies, triggers, and audit infrastructure.
-- =============================================================================

-- ── Enable required extensions ────────────────────────────────────────────────
create extension if not exists "uuid-ossp";
create extension if not exists "pg_trgm";  -- for similarity searches

-- =============================================================================
-- TABLE: trust_scores
-- Comprehensive risk score bundle per user. Single row per user, upserted.
-- =============================================================================
create table if not exists public.trust_scores (
    user_id                 uuid primary key references auth.users(id) on delete cascade,
    trust_score             smallint not null default 100 check (trust_score between 0 and 100),
    account_risk_score      smallint not null default 0   check (account_risk_score between 0 and 100),
    seller_risk_score       smallint not null default 0   check (seller_risk_score between 0 and 100),
    buyer_risk_score        smallint not null default 0   check (buyer_risk_score between 0 and 100),
    listing_risk_score      smallint not null default 0   check (listing_risk_score between 0 and 100),
    review_risk_score       smallint not null default 0   check (review_risk_score between 0 and 100),
    device_risk_score       smallint not null default 0   check (device_risk_score between 0 and 100),
    overall_risk_score      smallint not null default 0   check (overall_risk_score between 0 and 100),
    trust_level             smallint not null default 1   check (trust_level between 1 and 4),
    is_flagged              boolean  not null default false,
    is_suspended            boolean  not null default false,
    is_banned               boolean  not null default false,
    updated_at              timestamptz default now()
);

create index if not exists idx_trust_scores_overall  on public.trust_scores(overall_risk_score);
create index if not exists idx_trust_scores_flagged  on public.trust_scores(is_flagged) where is_flagged = true;
create index if not exists idx_trust_scores_banned   on public.trust_scores(is_banned)  where is_banned  = true;

-- =============================================================================
-- TABLE: device_risk_logs
-- One row per device detection event. Tracks emulators, VPN, travel, etc.
-- =============================================================================
create table if not exists public.device_risk_logs (
    id                      uuid primary key default uuid_generate_v4(),
    user_id                 uuid not null references auth.users(id) on delete cascade,
    device_id               text not null,
    device_fingerprint      text,
    ip_address              inet,
    country_code            char(2),
    city                    text,
    latitude                numeric(9,6),
    longitude               numeric(9,6),
    is_vpn                  boolean  not null default false,
    is_proxy                boolean  not null default false,
    is_tor                  boolean  not null default false,
    is_emulator             boolean  not null default false,
    is_rooted               boolean  not null default false,
    is_new_device           boolean  not null default false,
    accounts_on_device      smallint not null default 1,
    impossible_travel       boolean  not null default false,
    travel_speed_kmh        numeric(10,2),
    risk_score              smallint not null default 0 check (risk_score between 0 and 100),
    risk_flags              text[]   not null default '{}',
    created_at              timestamptz not null default now()
);

create index if not exists idx_device_logs_user       on public.device_risk_logs(user_id, created_at desc);
create index if not exists idx_device_logs_device     on public.device_risk_logs(device_id);
create index if not exists idx_device_logs_emulator   on public.device_risk_logs(is_emulator) where is_emulator = true;
create index if not exists idx_device_logs_travel     on public.device_risk_logs(impossible_travel) where impossible_travel = true;

-- =============================================================================
-- TABLE: login_risk_logs
-- Login attempts with risk analysis — brute force, stuffing, new device, etc.
-- =============================================================================
create table if not exists public.login_risk_logs (
    id                       uuid primary key default uuid_generate_v4(),
    user_id                  uuid not null references auth.users(id) on delete cascade,
    ip_address               inet,
    device_id                text,
    country_code             char(2),
    city                     text,
    success                  boolean  not null default true,
    failure_reason           text,
    is_new_location          boolean  not null default false,
    is_new_device            boolean  not null default false,
    failed_attempts_1h       smallint not null default 0,
    is_credential_stuffing   boolean  not null default false,
    is_account_sharing       boolean  not null default false,
    risk_score               smallint not null default 0 check (risk_score between 0 and 100),
    action_taken             text     check (action_taken in ('none','otp_required','temp_restriction','admin_review','blocked')),
    created_at               timestamptz not null default now()
);

create index if not exists idx_login_logs_user        on public.login_risk_logs(user_id, created_at desc);
create index if not exists idx_login_logs_ip          on public.login_risk_logs(ip_address);
create index if not exists idx_login_logs_failed      on public.login_risk_logs(success) where success = false;
create index if not exists idx_login_logs_stuffing    on public.login_risk_logs(is_credential_stuffing) where is_credential_stuffing = true;

-- =============================================================================
-- TABLE: signup_risk_logs
-- Signup attempts with risk signals — disposable email, automation, etc.
-- =============================================================================
create table if not exists public.signup_risk_logs (
    id                       uuid primary key default uuid_generate_v4(),
    user_id                  uuid references auth.users(id) on delete set null,
    email                    text     not null,
    device_id                text,
    ip_address               inet,
    is_disposable_email      boolean  not null default false,
    is_temp_email            boolean  not null default false,
    accounts_this_device     smallint not null default 0,
    accounts_this_ip         smallint not null default 0,
    signup_velocity_24h      smallint not null default 0,
    is_automated             boolean  not null default false,
    is_fake_profile          boolean  not null default false,
    risk_score               smallint not null default 0 check (risk_score between 0 and 100),
    action_taken             text     not null default 'none',
    created_at               timestamptz not null default now()
);

create index if not exists idx_signup_logs_email      on public.signup_risk_logs(email);
create index if not exists idx_signup_logs_ip         on public.signup_risk_logs(ip_address);
create index if not exists idx_signup_logs_device     on public.signup_risk_logs(device_id);
create index if not exists idx_signup_logs_automated  on public.signup_risk_logs(is_automated) where is_automated = true;

-- =============================================================================
-- TABLE: listing_risk_logs
-- Product moderation results — rule scan + AI scan + final decision.
-- =============================================================================
create table if not exists public.listing_risk_logs (
    id                       uuid primary key default uuid_generate_v4(),
    listing_id               uuid not null,
    seller_id                uuid not null references auth.users(id) on delete cascade,
    title                    text not null,
    description              text,
    category                 text,
    price                    numeric(12,2),
    keyword_violations       text[]   not null default '{}',
    obfuscation_detected     boolean  not null default false,
    duplicate_detected       boolean  not null default false,
    image_violations         text[]   not null default '{}',
    ai_risk_score            smallint not null default 0,
    ai_confidence            numeric(5,4) not null default 0,
    ai_reason                text,
    rule_risk_score          smallint not null default 0,
    final_risk_score         smallint not null default 0 check (final_risk_score between 0 and 100),
    decision                 text     not null default 'pending'
                             check (decision in ('pending','approved','rejected','held_for_review','reduced_visibility')),
    rejection_reason         text,
    processing_ms            bigint,
    created_at               timestamptz not null default now()
);

create index if not exists idx_listing_logs_seller    on public.listing_risk_logs(seller_id, created_at desc);
create index if not exists idx_listing_logs_listing   on public.listing_risk_logs(listing_id);
create index if not exists idx_listing_logs_decision  on public.listing_risk_logs(decision);
create index if not exists idx_listing_logs_high_risk on public.listing_risk_logs(final_risk_score) where final_risk_score >= 50;

-- =============================================================================
-- TABLE: moderation_queue
-- Central queue for all content awaiting moderation review.
-- =============================================================================
create table if not exists public.moderation_queue (
    id                       uuid primary key default uuid_generate_v4(),
    content_type             text     not null check (content_type in ('listing','review','profile','message','comment')),
    content_id               uuid     not null,
    submitter_id             uuid     not null references auth.users(id) on delete cascade,
    priority                 smallint not null default 5 check (priority between 1 and 10),
    status                   text     not null default 'pending'
                             check (status in ('pending','processing','completed','escalated','cancelled')),
    assigned_to              uuid references auth.users(id) on delete set null,
    risk_score               smallint not null default 0 check (risk_score between 0 and 100),
    auto_decision            text,
    admin_decision           text,
    admin_note               text,
    created_at               timestamptz not null default now(),
    completed_at             timestamptz
);

create index if not exists idx_modq_status     on public.moderation_queue(status, created_at asc);
create index if not exists idx_modq_submitter  on public.moderation_queue(submitter_id);
create index if not exists idx_modq_priority   on public.moderation_queue(priority, created_at asc) where status = 'pending';

-- =============================================================================
-- TABLE: moderation_decisions
-- Recorded decisions (auto or admin) for every queue item.
-- =============================================================================
create table if not exists public.moderation_decisions (
    id                       uuid primary key default uuid_generate_v4(),
    queue_item_id            uuid references public.moderation_queue(id) on delete set null,
    content_type             text     not null,
    content_id               uuid     not null,
    decision                 text     not null check (decision in ('approved','rejected','held_for_review','reduced_visibility','escalated')),
    decided_by               text     not null,  -- 'auto' or 'admin:{user_id}'
    reason                   text,
    rule_violations          text[]   not null default '{}',
    ai_recommendation        text,
    final_risk_score         smallint not null default 0,
    seller_notified          boolean  not null default false,
    created_at               timestamptz not null default now()
);

create index if not exists idx_moddec_content   on public.moderation_decisions(content_type, content_id);
create index if not exists idx_moddec_decision  on public.moderation_decisions(decision);
create index if not exists idx_moddec_created   on public.moderation_decisions(created_at desc);

-- =============================================================================
-- TABLE: moderation_appeals
-- Seller/buyer appeals against moderation decisions.
-- =============================================================================
create table if not exists public.moderation_appeals (
    id                       uuid primary key default uuid_generate_v4(),
    decision_id              uuid references public.moderation_decisions(id) on delete set null,
    appellant_id             uuid     not null references auth.users(id) on delete cascade,
    content_type             text     not null,
    content_id               uuid     not null,
    appeal_reason            text     not null,
    additional_info          text,
    evidence_urls            text[]   not null default '{}',
    status                   text     not null default 'pending'
                             check (status in ('pending','under_review','approved','rejected','escalated')),
    admin_decision           text,
    admin_note               text,
    reviewed_by              uuid references auth.users(id) on delete set null,
    created_at               timestamptz not null default now(),
    updated_at               timestamptz default now()
);

create index if not exists idx_appeals_appellant on public.moderation_appeals(appellant_id, created_at desc);
create index if not exists idx_appeals_status    on public.moderation_appeals(status) where status = 'pending';

-- =============================================================================
-- TABLE: review_risk_logs
-- Review moderation results — authenticity, spam, fake detection.
-- =============================================================================
create table if not exists public.review_risk_logs (
    id                       uuid primary key default uuid_generate_v4(),
    review_id                uuid     not null,
    reviewer_id              uuid     not null references auth.users(id) on delete cascade,
    reviewed_entity_id       uuid     not null,
    reviewed_entity_type     text     not null check (reviewed_entity_type in ('product','seller','buyer')),
    rating                   smallint not null check (rating between 1 and 5),
    content                  text     not null,
    reviewer_score           smallint not null default 0   check (reviewer_score between 0 and 100),
    authenticity_score       smallint not null default 100 check (authenticity_score between 0 and 100),
    spam_detected            boolean  not null default false,
    fake_review_detected     boolean  not null default false,
    abuse_detected           boolean  not null default false,
    manipulation_detected    boolean  not null default false,
    risk_score               smallint not null default 0 check (risk_score between 0 and 100),
    decision                 text     not null default 'approved'
                             check (decision in ('approved','held_for_review','rejected')),
    created_at               timestamptz not null default now()
);

create index if not exists idx_review_logs_reviewer  on public.review_risk_logs(reviewer_id);
create index if not exists idx_review_logs_entity    on public.review_risk_logs(reviewed_entity_id);
create index if not exists idx_review_logs_fake      on public.review_risk_logs(fake_review_detected) where fake_review_detected = true;

-- =============================================================================
-- TABLE: seller_trust_levels
-- Per-seller trust level tracking, cooldowns, and progression stats.
-- =============================================================================
create table if not exists public.seller_trust_levels (
    id                           uuid primary key default uuid_generate_v4(),
    seller_id                    uuid     not null unique references auth.users(id) on delete cascade,
    trust_level                  smallint not null default 1 check (trust_level between 1 and 4),
    total_listings               int      not null default 0,
    approved_listings            int      not null default 0,
    rejected_listings            int      not null default 0,
    total_sales                  int      not null default 0,
    avg_rating                   numeric(3,2) not null default 0,
    violation_count              int      not null default 0,
    cooldown_hours               int      not null default 0,
    next_listing_allowed_at      timestamptz,
    is_verified                  boolean  not null default false,
    is_restricted                boolean  not null default false,
    updated_at                   timestamptz not null default now()
);

create index if not exists idx_seller_trust_level    on public.seller_trust_levels(trust_level);
create index if not exists idx_seller_cooldown       on public.seller_trust_levels(next_listing_allowed_at) where next_listing_allowed_at is not null;

-- =============================================================================
-- TABLE: audit_logs
-- Immutable audit trail for all trust & safety actions.
-- =============================================================================
create table if not exists public.audit_logs (
    id                       uuid primary key default uuid_generate_v4(),
    actor_id                 uuid     not null,
    actor_type               text     not null check (actor_type in ('user','admin','system')),
    action                   text     not null,
    target_type              text     not null,
    target_id                uuid     not null,
    metadata                 jsonb    default '{}',
    ip_address               inet,
    created_at               timestamptz not null default now()
);

create index if not exists idx_audit_actor    on public.audit_logs(actor_id, created_at desc);
create index if not exists idx_audit_target   on public.audit_logs(target_type, target_id);
create index if not exists idx_audit_action   on public.audit_logs(action);

-- =============================================================================
-- ROW LEVEL SECURITY POLICIES
-- =============================================================================

alter table public.trust_scores          enable row level security;
alter table public.device_risk_logs      enable row level security;
alter table public.login_risk_logs       enable row level security;
alter table public.signup_risk_logs      enable row level security;
alter table public.listing_risk_logs     enable row level security;
alter table public.moderation_queue      enable row level security;
alter table public.moderation_decisions  enable row level security;
alter table public.moderation_appeals    enable row level security;
alter table public.review_risk_logs      enable row level security;
alter table public.seller_trust_levels   enable row level security;
alter table public.audit_logs            enable row level security;

-- trust_scores: users can read their own; admins can read all
create policy "Users can view own trust score"
    on public.trust_scores for select
    using (auth.uid() = user_id);

create policy "Service role full access to trust_scores"
    on public.trust_scores for all
    using (auth.role() = 'service_role');

-- device_risk_logs: users can view own
create policy "Users view own device logs"
    on public.device_risk_logs for select
    using (auth.uid() = user_id);

create policy "Service role full access to device_risk_logs"
    on public.device_risk_logs for all
    using (auth.role() = 'service_role');

-- login_risk_logs: users can view own
create policy "Users view own login logs"
    on public.login_risk_logs for select
    using (auth.uid() = user_id);

create policy "Service role full access to login_risk_logs"
    on public.login_risk_logs for all
    using (auth.role() = 'service_role');

-- listing_risk_logs: sellers see own
create policy "Sellers view own listing logs"
    on public.listing_risk_logs for select
    using (auth.uid() = seller_id);

create policy "Service role full access to listing_risk_logs"
    on public.listing_risk_logs for all
    using (auth.role() = 'service_role');

-- moderation_appeals: appellants can read their own; can insert
create policy "Users view own appeals"
    on public.moderation_appeals for select
    using (auth.uid() = appellant_id);

create policy "Users can submit appeals"
    on public.moderation_appeals for insert
    with check (auth.uid() = appellant_id);

create policy "Service role full access to moderation_appeals"
    on public.moderation_appeals for all
    using (auth.role() = 'service_role');

-- seller_trust_levels: sellers can read their own
create policy "Sellers view own trust level"
    on public.seller_trust_levels for select
    using (auth.uid() = seller_id);

create policy "Service role full access to seller_trust_levels"
    on public.seller_trust_levels for all
    using (auth.role() = 'service_role');

-- moderation_queue, decisions, signup_logs: service role only
create policy "Service role only moderation_queue"
    on public.moderation_queue for all
    using (auth.role() = 'service_role');

create policy "Service role only moderation_decisions"
    on public.moderation_decisions for all
    using (auth.role() = 'service_role');

create policy "Service role only signup_risk_logs"
    on public.signup_risk_logs for all
    using (auth.role() = 'service_role');

create policy "Service role only review_risk_logs"
    on public.review_risk_logs for all
    using (auth.role() = 'service_role');

create policy "Service role only audit_logs"
    on public.audit_logs for all
    using (auth.role() = 'service_role');

-- =============================================================================
-- TRIGGERS
-- =============================================================================

-- Auto-update updated_at on trust_scores
create or replace function public.update_updated_at()
returns trigger language plpgsql as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

create trigger trust_scores_updated_at
    before update on public.trust_scores
    for each row execute function public.update_updated_at();

create trigger seller_trust_levels_updated_at
    before update on public.seller_trust_levels
    for each row execute function public.update_updated_at();

create trigger moderation_appeals_updated_at
    before update on public.moderation_appeals
    for each row execute function public.update_updated_at();

-- Auto-insert trust_scores row on new user
create or replace function public.init_trust_score_for_new_user()
returns trigger language plpgsql security definer as $$
begin
    insert into public.trust_scores (user_id)
    values (new.id)
    on conflict (user_id) do nothing;

    insert into public.seller_trust_levels (seller_id, trust_level)
    values (new.id, 1)
    on conflict (seller_id) do nothing;

    return new;
end;
$$;

create trigger on_new_user_init_trust
    after insert on auth.users
    for each row execute function public.init_trust_score_for_new_user();

-- Audit log trigger (log all moderation decisions)
create or replace function public.audit_moderation_decision()
returns trigger language plpgsql security definer as $$
begin
    insert into public.audit_logs (actor_id, actor_type, action, target_type, target_id, metadata)
    values (
        coalesce(auth.uid(), '00000000-0000-0000-0000-000000000000'),
        case when auth.uid() is null then 'system' else 'admin' end,
        'moderation_decision:' || new.decision,
        new.content_type,
        new.content_id,
        jsonb_build_object(
            'risk_score', new.final_risk_score,
            'decided_by', new.decided_by,
            'reason', new.reason
        )
    );
    return new;
end;
$$;

create trigger audit_on_moderation_decision
    after insert on public.moderation_decisions
    for each row execute function public.audit_moderation_decision();

-- Realtime: enable for moderation queue and appeals
alter publication supabase_realtime add table public.moderation_queue;
alter publication supabase_realtime add table public.moderation_appeals;
alter publication supabase_realtime add table public.trust_scores;
alter publication supabase_realtime add table public.seller_trust_levels;
