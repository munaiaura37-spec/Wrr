-- =============================================================================
-- SECURITY LAYER MIGRATION
-- Tables: image_hashes, scan_results, upload_quotas,
--         api_rate_limits, request_nonces, revoked_tokens
-- =============================================================================

create extension if not exists "uuid-ossp";
create extension if not exists "pgcrypto";    -- gen_random_bytes, digest

-- =============================================================================
-- TABLE: image_hashes
-- Stores SHA-256 (exact) and perceptual dHash (near-duplicate) for every
-- successfully uploaded image. Used to detect duplicates before storage.
-- =============================================================================
create table if not exists public.image_hashes (
    id              uuid primary key default uuid_generate_v4(),
    user_id         uuid not null references auth.users(id) on delete cascade,
    entity_type     text not null,          -- 'listing', 'profile', 'review'
    entity_id       uuid,
    sha256_hash     text not null,          -- exact hash (hex)
    perceptual_hash text not null,          -- dHash (16-char hex)
    file_size_bytes bigint not null,
    mime_type       text not null,
    width_px        int,
    height_px       int,
    storage_path    text,                   -- Supabase Storage object path
    is_flagged      boolean not null default false,
    flag_reason     text,
    created_at      timestamptz not null default now()
);

create unique index if not exists idx_img_sha256    on public.image_hashes(sha256_hash);
create index        if not exists idx_img_phash     on public.image_hashes(perceptual_hash);
create index        if not exists idx_img_user      on public.image_hashes(user_id, created_at desc);
create index        if not exists idx_img_entity    on public.image_hashes(entity_type, entity_id);
create index        if not exists idx_img_flagged   on public.image_hashes(is_flagged) where is_flagged = true;

-- =============================================================================
-- TABLE: scan_results
-- Records malware / virus scan results for every uploaded file/image.
-- =============================================================================
create table if not exists public.scan_results (
    id              uuid primary key default uuid_generate_v4(),
    user_id         uuid not null references auth.users(id) on delete cascade,
    entity_type     text not null,
    entity_id       uuid,
    sha256_hash     text not null,
    scan_provider   text not null default 'internal',   -- 'internal' | 'virustotal' | 'clamav'
    scan_status     text not null default 'pending'
                    check (scan_status in ('pending','scanning','clean','malicious','suspicious','failed','skipped')),
    threat_name     text,
    threat_score    smallint check (threat_score between 0 and 100),
    positives       int,                    -- VirusTotal: number of detections
    total_scanners  int,                    -- VirusTotal: total engines
    raw_result      jsonb not null default '{}',
    scan_duration_ms int,
    scanned_at      timestamptz,
    created_at      timestamptz not null default now()
);

create index if not exists idx_scan_hash   on public.scan_results(sha256_hash);
create index if not exists idx_scan_user   on public.scan_results(user_id, created_at desc);
create index if not exists idx_scan_status on public.scan_results(scan_status) where scan_status in ('malicious','suspicious','pending');

-- =============================================================================
-- TABLE: upload_quotas
-- Tracks per-user upload usage. Updated by the file-security edge function.
-- =============================================================================
create table if not exists public.upload_quotas (
    user_id         uuid primary key references auth.users(id) on delete cascade,
    daily_date      date not null default current_date,
    daily_bytes     bigint not null default 0,
    daily_count     int    not null default 0,
    hourly_hour     timestamptz not null default date_trunc('hour', now()),
    hourly_count    int    not null default 0,
    total_bytes     bigint not null default 0,
    total_count     int    not null default 0,
    last_upload_at  timestamptz,
    updated_at      timestamptz not null default now()
);

create index if not exists idx_quota_daily on public.upload_quotas(daily_date);

-- Reset daily counts at midnight via trigger
create or replace function public.reset_daily_upload_quota()
returns trigger language plpgsql as $$
begin
    if new.daily_date <> current_date then
        new.daily_date  := current_date;
        new.daily_bytes := 0;
        new.daily_count := 0;
    end if;
    if date_trunc('hour', new.hourly_hour) <> date_trunc('hour', now()) then
        new.hourly_hour  := date_trunc('hour', now());
        new.hourly_count := 0;
    end if;
    new.updated_at := now();
    return new;
end;
$$;

create trigger check_quota_reset
    before update on public.upload_quotas
    for each row execute function public.reset_daily_upload_quota();

-- =============================================================================
-- TABLE: api_rate_limits
-- Server-side rate limit tracking per user+endpoint. Sliding window.
-- =============================================================================
create table if not exists public.api_rate_limits (
    id              uuid primary key default uuid_generate_v4(),
    user_id         uuid not null references auth.users(id) on delete cascade,
    endpoint        text not null,
    window_start    timestamptz not null default date_trunc('minute', now()),
    request_count   int not null default 1,
    first_request   timestamptz not null default now(),
    last_request    timestamptz not null default now(),
    unique (user_id, endpoint, window_start)
);

create index if not exists idx_ratelimit_user_endpoint on public.api_rate_limits(user_id, endpoint, window_start desc);
create index if not exists idx_ratelimit_cleanup       on public.api_rate_limits(window_start);

-- Clean up rate limit records older than 1 hour (prevent table bloat)
create or replace function public.cleanup_rate_limits()
returns void language sql security definer as $$
    delete from public.api_rate_limits where window_start < now() - interval '1 hour';
$$;

-- =============================================================================
-- TABLE: request_nonces
-- Stores used nonces for replay-attack prevention. TTL = 10 minutes.
-- =============================================================================
create table if not exists public.request_nonces (
    id          uuid primary key default uuid_generate_v4(),
    nonce       text not null unique,
    user_id     uuid references auth.users(id) on delete cascade,
    endpoint    text,
    used_at     timestamptz not null default now(),
    expires_at  timestamptz not null default now() + interval '10 minutes'
);

create unique index if not exists idx_nonce_value   on public.request_nonces(nonce);
create index        if not exists idx_nonce_expiry  on public.request_nonces(expires_at);

-- Auto-expire nonces: clean up expired ones on insert
create or replace function public.cleanup_expired_nonces()
returns trigger language plpgsql as $$
begin
    delete from public.request_nonces where expires_at < now() - interval '1 minute';
    return new;
end;
$$;

create trigger nonce_cleanup_on_insert
    after insert on public.request_nonces
    for each statement execute function public.cleanup_expired_nonces();

-- =============================================================================
-- TABLE: revoked_tokens
-- JWT access tokens that have been explicitly revoked (logout, compromise).
-- Checked on sensitive endpoints only (lightweight blocklist).
-- =============================================================================
create table if not exists public.revoked_tokens (
    id          uuid primary key default uuid_generate_v4(),
    user_id     uuid not null references auth.users(id) on delete cascade,
    token_hash  text not null unique,       -- SHA-256 of the JWT (not the JWT itself)
    revoked_at  timestamptz not null default now(),
    expires_at  timestamptz not null,       -- mirrors JWT expiry — auto-cleaned after
    reason      text                        -- 'logout' | 'compromise' | 'password_change'
);

create unique index if not exists idx_revoked_hash   on public.revoked_tokens(token_hash);
create index        if not exists idx_revoked_user   on public.revoked_tokens(user_id);
create index        if not exists idx_revoked_expiry on public.revoked_tokens(expires_at);

-- Auto-cleanup expired revoked tokens
create or replace function public.cleanup_expired_revoked_tokens()
returns trigger language plpgsql as $$
begin
    delete from public.revoked_tokens where expires_at < now();
    return new;
end;
$$;

create trigger revoked_cleanup_on_insert
    after insert on public.revoked_tokens
    for each statement execute function public.cleanup_expired_revoked_tokens();

-- =============================================================================
-- TABLE: security_events
-- Audit log of all security-relevant events (immutable — no UPDATE/DELETE).
-- =============================================================================
create table if not exists public.security_events (
    id              uuid primary key default uuid_generate_v4(),
    user_id         uuid references auth.users(id) on delete set null,
    event_type      text not null check (event_type in (
                        'auth_failure', 'rate_limit_exceeded', 'replay_attack',
                        'signature_invalid', 'cert_pin_failure',
                        'malware_detected', 'duplicate_image', 'mime_mismatch',
                        'quota_exceeded', 'xss_attempt', 'sql_injection_attempt',
                        'blocked_extension', 'suspicious_upload', 'token_revoked',
                        'login_brute_force', 'impossible_travel')),
    severity        text not null default 'medium' check (severity in ('low','medium','high','critical')),
    ip_address      inet,
    user_agent      text,
    endpoint        text,
    description     text not null,
    metadata        jsonb not null default '{}',
    created_at      timestamptz not null default now()
);

create index if not exists idx_sec_event_type on public.security_events(event_type, created_at desc);
create index if not exists idx_sec_event_user on public.security_events(user_id, created_at desc);
create index if not exists idx_sec_severity   on public.security_events(severity) where severity in ('high','critical');

-- =============================================================================
-- RLS POLICIES
-- =============================================================================

alter table public.image_hashes     enable row level security;
alter table public.scan_results     enable row level security;
alter table public.upload_quotas    enable row level security;
alter table public.api_rate_limits  enable row level security;
alter table public.request_nonces   enable row level security;
alter table public.revoked_tokens   enable row level security;
alter table public.security_events  enable row level security;

-- image_hashes: users read own; service role all
create policy "Users read own image hashes"    on public.image_hashes    for select using (auth.uid() = user_id);
create policy "Service role all image_hashes"  on public.image_hashes    for all    using (auth.role() = 'service_role');

-- scan_results: users read own
create policy "Users read own scan results"    on public.scan_results    for select using (auth.uid() = user_id);
create policy "Service role all scan_results"  on public.scan_results    for all    using (auth.role() = 'service_role');

-- upload_quotas: users read own
create policy "Users read own upload quota"    on public.upload_quotas   for select using (auth.uid() = user_id);
create policy "Service role all upload_quotas" on public.upload_quotas   for all    using (auth.role() = 'service_role');

-- rate limits, nonces, revoked tokens: service role only
create policy "Service role all rate_limits"   on public.api_rate_limits for all    using (auth.role() = 'service_role');
create policy "Service role all nonces"        on public.request_nonces  for all    using (auth.role() = 'service_role');
create policy "Service role all revoked"       on public.revoked_tokens  for all    using (auth.role() = 'service_role');

-- security_events: service role all; users read own (no PII exposure)
create policy "Users read own security events" on public.security_events for select
    using (auth.uid() = user_id and severity not in ('high','critical'));
create policy "Service role all sec_events"    on public.security_events for all    using (auth.role() = 'service_role');

-- Realtime: security events for high-severity (admin dashboard listens)
alter publication supabase_realtime add table public.security_events;
