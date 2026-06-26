-- =============================================================================
-- USER FEATURES MIGRATION
-- Tables: notifications, activity_timeline, feature_flags, user_feature_flags,
--         data_export_requests, account_deletion_requests, account_health_snapshots
-- =============================================================================

create extension if not exists "uuid-ossp";

-- =============================================================================
-- TABLE: notifications
-- =============================================================================
create table if not exists public.notifications (
    id               uuid primary key default uuid_generate_v4(),
    user_id          uuid not null references auth.users(id) on delete cascade,
    type             text not null check (type in (
                         'new_follower','warning','review_received','listing_approved',
                         'listing_rejected','listing_held','appeal_resolved','trust_level_up',
                         'account_verified','account_suspended','cooldown_applied',
                         'price_alert','milestone','system','moderation_decision','report_ready')),
    title            text not null,
    body             text not null,
    image_url        text,
    action_url       text,   -- deep-link within app
    actor_id         uuid references auth.users(id) on delete set null,
    entity_type      text,   -- listing, review, appeal, etc.
    entity_id        uuid,
    is_read          boolean not null default false,
    is_push_sent     boolean not null default false,
    group_key        text,   -- groups notifications (e.g. "followers")
    priority         text not null default 'normal' check (priority in ('low','normal','high','urgent')),
    expires_at       timestamptz,
    created_at       timestamptz not null default now()
);

create index if not exists idx_notif_user_unread  on public.notifications(user_id, is_read, created_at desc);
create index if not exists idx_notif_user_type    on public.notifications(user_id, type, created_at desc);
create index if not exists idx_notif_group        on public.notifications(user_id, group_key) where group_key is not null;

-- =============================================================================
-- TABLE: notification_preferences
-- =============================================================================
create table if not exists public.notification_preferences (
    user_id              uuid primary key references auth.users(id) on delete cascade,
    new_follower         boolean not null default true,
    warnings             boolean not null default true,
    reviews              boolean not null default true,
    listing_decisions    boolean not null default true,
    appeals              boolean not null default true,
    trust_updates        boolean not null default true,
    milestones           boolean not null default true,
    system_alerts        boolean not null default true,
    push_enabled         boolean not null default true,
    push_token           text,
    push_platform        text check (push_platform in ('fcm','apns')),
    quiet_hours_start    smallint check (quiet_hours_start between 0 and 23),
    quiet_hours_end      smallint check (quiet_hours_end between 0 and 23),
    updated_at           timestamptz not null default now()
);

-- =============================================================================
-- TABLE: activity_timeline
-- =============================================================================
create table if not exists public.activity_timeline (
    id               uuid primary key default uuid_generate_v4(),
    user_id          uuid not null references auth.users(id) on delete cascade,
    event_type       text not null check (event_type in (
                         'listing_created','listing_updated','listing_deleted','price_changed',
                         'listing_sold','review_received','review_left','account_verified',
                         'trust_level_changed','moderation_decision','appeal_submitted',
                         'appeal_resolved','follower_gained','follower_lost',
                         'warning_issued','cooldown_applied','login_new_device',
                         'password_changed','data_exported','account_deletion_requested')),
    title            text not null,
    description      text,
    metadata         jsonb not null default '{}',
    entity_type      text,
    entity_id        uuid,
    actor_id         uuid references auth.users(id) on delete set null,
    is_admin_action  boolean not null default false,
    icon             text,   -- icon name hint for UI
    color            text,   -- color hint for UI
    created_at       timestamptz not null default now()
);

create index if not exists idx_timeline_user       on public.activity_timeline(user_id, created_at desc);
create index if not exists idx_timeline_event_type on public.activity_timeline(user_id, event_type);
create index if not exists idx_timeline_admin      on public.activity_timeline(is_admin_action) where is_admin_action = true;

-- =============================================================================
-- TABLE: account_health_snapshots
-- Weekly snapshot of a user's account health metrics.
-- =============================================================================
create table if not exists public.account_health_snapshots (
    id                      uuid primary key default uuid_generate_v4(),
    user_id                 uuid not null references auth.users(id) on delete cascade,
    week_start              date not null,
    trust_score             smallint not null default 100,
    trust_level             smallint not null default 1,
    is_verified             boolean not null default false,
    active_warnings         int not null default 0,
    total_warnings          int not null default 0,
    listings_this_week      int not null default 0,
    sales_this_week         int not null default 0,
    revenue_this_week       numeric(12,2) not null default 0,
    reviews_received        int not null default 0,
    avg_rating_this_week    numeric(3,2) not null default 0,
    moderation_decisions    int not null default 0,
    appeals_submitted       int not null default 0,
    appeals_resolved        int not null default 0,
    health_score            smallint not null default 100 check (health_score between 0 and 100),
    health_band             text not null default 'Excellent' check (health_band in ('Excellent','Good','Fair','At Risk','Critical')),
    recommendations         text[] not null default '{}',
    created_at              timestamptz not null default now(),
    unique (user_id, week_start)
);

create index if not exists idx_health_user_week on public.account_health_snapshots(user_id, week_start desc);

-- =============================================================================
-- TABLE: feature_flags
-- Remote config / feature flags — admin-controlled.
-- =============================================================================
create table if not exists public.feature_flags (
    id                  uuid primary key default uuid_generate_v4(),
    flag_key            text not null unique,
    display_name        text not null,
    description         text,
    is_enabled          boolean not null default false,
    rollout_percentage  smallint not null default 0 check (rollout_percentage between 0 and 100),
    target_user_types   text[] not null default '{}',   -- ['buyer','seller','all']
    target_trust_levels int[]  not null default '{}',   -- [1,2,3,4]
    config_json         jsonb  not null default '{}',   -- arbitrary config payload
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now()
);

create index if not exists idx_flags_enabled on public.feature_flags(is_enabled) where is_enabled = true;

-- Seed default flags
insert into public.feature_flags (flag_key, display_name, description, is_enabled, rollout_percentage)
values
  ('enhanced_product_listing',   'Enhanced Listing Editor',       'Rich editor with image reordering', false, 0),
  ('ai_price_suggestions',       'AI Price Suggestions',          'Suggest optimal listing price', false, 0),
  ('buyer_protection_v2',        'Buyer Protection V2',           'Enhanced dispute flow', false, 0),
  ('new_trust_dashboard',        'New Trust Dashboard',           'Redesigned trust dashboard UI', false, 0),
  ('questionnaire_system',       'Questionnaire System',          'In-app feedback surveys', true, 100),
  ('push_notifications',         'Push Notifications',            'FCM push notification delivery', true, 100),
  ('data_export',                'Data Export',                   'GDPR data download', true, 100),
  ('activity_timeline',          'Activity Timeline',             'Per-user event history', true, 100),
  ('account_health_dashboard',   'Account Health Dashboard',      'Weekly health metrics', true, 100),
  ('feature_flags_ui',           'Feature Flags UI',              'Show debug flag panel to users', false, 0)
on conflict (flag_key) do nothing;

-- =============================================================================
-- TABLE: user_feature_flags
-- Per-user flag overrides (for A/B testing or specific user enablement).
-- =============================================================================
create table if not exists public.user_feature_flags (
    id               uuid primary key default uuid_generate_v4(),
    user_id          uuid not null references auth.users(id) on delete cascade,
    flag_key         text not null,
    is_enabled       boolean not null,
    config_json      jsonb not null default '{}',
    override_reason  text,
    created_at       timestamptz not null default now(),
    unique (user_id, flag_key)
);

create index if not exists idx_uff_user on public.user_feature_flags(user_id);

-- =============================================================================
-- TABLE: data_export_requests
-- GDPR data export tracking.
-- =============================================================================
create table if not exists public.data_export_requests (
    id              uuid primary key default uuid_generate_v4(),
    user_id         uuid not null references auth.users(id) on delete cascade,
    status          text not null default 'pending' check (status in ('pending','processing','ready','downloaded','expired','failed')),
    download_url    text,
    expires_at      timestamptz,
    file_size_bytes bigint,
    requested_at    timestamptz not null default now(),
    ready_at        timestamptz,
    downloaded_at   timestamptz
);

create index if not exists idx_export_user on public.data_export_requests(user_id, requested_at desc);

-- =============================================================================
-- TABLE: account_deletion_requests
-- Two-step account deletion with grace period.
-- =============================================================================
create table if not exists public.account_deletion_requests (
    id               uuid primary key default uuid_generate_v4(),
    user_id          uuid not null references auth.users(id) on delete cascade,
    reason           text,
    feedback         text,
    status           text not null default 'pending' check (status in ('pending','confirmed','cancelled','completed','failed')),
    scheduled_for    timestamptz not null,   -- 30-day grace period
    confirmed_at     timestamptz,
    cancelled_at     timestamptz,
    completed_at     timestamptz,
    ip_address       inet,
    created_at       timestamptz not null default now(),
    unique (user_id, status)
);

create index if not exists idx_deletion_user   on public.account_deletion_requests(user_id);
create index if not exists idx_deletion_sched  on public.account_deletion_requests(scheduled_for) where status = 'confirmed';

-- =============================================================================
-- RLS POLICIES
-- =============================================================================

alter table public.notifications               enable row level security;
alter table public.notification_preferences    enable row level security;
alter table public.activity_timeline           enable row level security;
alter table public.account_health_snapshots    enable row level security;
alter table public.feature_flags               enable row level security;
alter table public.user_feature_flags          enable row level security;
alter table public.data_export_requests        enable row level security;
alter table public.account_deletion_requests   enable row level security;

-- notifications: own read/update; service role all
create policy "Users read own notifications"     on public.notifications for select  using (auth.uid() = user_id);
create policy "Users update own notifications"   on public.notifications for update  using (auth.uid() = user_id);
create policy "Service role all notifications"   on public.notifications for all     using (auth.role() = 'service_role');

-- notification_preferences
create policy "Users manage own prefs"    on public.notification_preferences for all using (auth.uid() = user_id);
create policy "Service role all prefs"    on public.notification_preferences for all using (auth.role() = 'service_role');

-- activity_timeline
create policy "Users read own timeline"   on public.activity_timeline for select using (auth.uid() = user_id);
create policy "Service role all timeline" on public.activity_timeline for all    using (auth.role() = 'service_role');

-- account_health_snapshots
create policy "Users read own health"     on public.account_health_snapshots for select using (auth.uid() = user_id);
create policy "Service role all health"   on public.account_health_snapshots for all    using (auth.role() = 'service_role');

-- feature_flags: everyone can read (to evaluate flags client-side)
create policy "Anyone reads feature flags"   on public.feature_flags for select using (auth.uid() is not null);
create policy "Service role all flags"       on public.feature_flags for all    using (auth.role() = 'service_role');

-- user_feature_flags
create policy "Users read own flag overrides"  on public.user_feature_flags for select using (auth.uid() = user_id);
create policy "Service role all flag overrides" on public.user_feature_flags for all   using (auth.role() = 'service_role');

-- data_export_requests
create policy "Users manage own exports"   on public.data_export_requests for all using (auth.uid() = user_id);
create policy "Service role all exports"   on public.data_export_requests for all using (auth.role() = 'service_role');

-- account_deletion_requests
create policy "Users manage own deletions" on public.account_deletion_requests for all using (auth.uid() = user_id);
create policy "Service role all deletions" on public.account_deletion_requests for all using (auth.role() = 'service_role');

-- =============================================================================
-- TRIGGERS
-- =============================================================================

create or replace function public.update_feature_flag_updated_at()
returns trigger language plpgsql as $$
begin new.updated_at = now(); return new; end;
$$;

create trigger ff_updated_at
    before update on public.feature_flags
    for each row execute function public.update_feature_flag_updated_at();

-- Auto-create notification_preferences on new user
create or replace function public.init_notification_prefs()
returns trigger language plpgsql security definer as $$
begin
    insert into public.notification_preferences (user_id)
    values (new.id)
    on conflict (user_id) do nothing;
    return new;
end;
$$;

create trigger on_new_user_init_notif_prefs
    after insert on auth.users
    for each row execute function public.init_notification_prefs();

-- Auto-log timeline event when a notification is inserted
create or replace function public.log_notification_as_timeline()
returns trigger language plpgsql security definer as $$
begin
    if new.type in ('listing_approved','listing_rejected','moderation_decision',
                     'account_verified','trust_level_up','warning','appeal_resolved') then
        insert into public.activity_timeline
            (user_id, event_type, title, description, entity_type, entity_id,
             actor_id, is_admin_action, icon, color)
        values (
            new.user_id,
            case new.type
                when 'listing_approved'      then 'moderation_decision'
                when 'listing_rejected'      then 'moderation_decision'
                when 'account_verified'      then 'account_verified'
                when 'trust_level_up'        then 'trust_level_changed'
                when 'warning'               then 'warning_issued'
                when 'appeal_resolved'       then 'appeal_resolved'
                else 'moderation_decision'
            end,
            new.title,
            new.body,
            new.entity_type,
            new.entity_id,
            new.actor_id,
            true,
            case new.type
                when 'listing_approved' then 'check_circle'
                when 'listing_rejected' then 'cancel'
                when 'account_verified' then 'verified'
                when 'trust_level_up'   then 'star'
                when 'warning'          then 'warning'
                else 'info'
            end,
            case new.type
                when 'listing_approved' then '#4CAF50'
                when 'listing_rejected' then '#F44336'
                when 'warning'          then '#FF9800'
                when 'account_verified' then '#2196F3'
                when 'trust_level_up'   then '#FFB300'
                else '#9E9E9E'
            end
        );
    end if;
    return new;
end;
$$;

create trigger auto_timeline_from_notification
    after insert on public.notifications
    for each row execute function public.log_notification_as_timeline();

-- Realtime
alter publication supabase_realtime add table public.notifications;
alter publication supabase_realtime add table public.feature_flags;
