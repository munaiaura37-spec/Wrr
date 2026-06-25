-- ============================================================================
-- SELLORA MARKETPLACE SCHEMA (SUPABASE)
-- ============================================================================

-- Enable UUID generation extension
create extension if not exists "uuid-ossp";

-- Drop existing tables if they exist (clean setup)
drop table if exists messages;
drop table if exists chat_participants;
drop table if exists chats;
drop table if exists job_applications;
drop table if exists jobs;
drop table if exists product_reports;
drop table if exists product_saves;
drop table if exists product_comments;
drop table if exists product_images;
drop table if exists products;
drop table if exists shops;
drop table if exists profiles;
drop table if exists auth_devices;
drop table if exists auth_events;
drop table if exists otp_rate_limits;
drop table if exists exchange_rates;

-- 1. PROFILES Table
create table profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    email text not null,
    username text unique,
    full_name text,
    avatar_url text,
    bio text,
    country_code varchar(10) default 'US',
    country_name text default 'United States',
    city text,
    preferred_currency varchar(10) default 'USD',
    is_email_verified boolean default false,
    is_seller boolean default false,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 2. SHOPS Table
create table shops (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid not null references profiles(id) on delete cascade unique,
    shop_name text not null,
    shop_slug text not null unique,
    logo_url text,
    banner_url text,
    description text,
    country_code varchar(10) default 'US',
    city text,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 3. CATEGORIES Table
create table categories (
    id uuid primary key default gen_random_uuid(),
    name text not null unique,
    slug text not null unique,
    parent_id uuid references categories(id) on delete cascade,
    icon text,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 4. PRODUCTS Table
create table products (
    id uuid primary key default gen_random_uuid(),
    seller_id uuid not null references profiles(id) on delete cascade,
    title text not null,
    slug text,
    description text,
    category_id uuid not null references categories(id),
    subcategory_id uuid references categories(id),
    price_amount numeric(12, 2) not null check (price_amount >= 0),
    currency_code varchar(10) not null default 'USD',
    country_code varchar(10) not null default 'US',
    country_name text not null default 'United States',
    city text not null,
    condition text not null check (condition in ('new', 'like_new', 'good', 'fair', 'poor')),
    quantity integer not null default 1 check (quantity >= 0),
    status text not null default 'active' check (status in ('active', 'draft', 'sold', 'hidden')),
    comments_enabled boolean default true not null,
    negotiable boolean default false not null,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 5. PRODUCT IMAGES Table
create table product_images (
    id uuid primary key default gen_random_uuid(),
    product_id uuid not null references products(id) on delete cascade,
    storage_path text not null,
    sort_order integer default 0 not null,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 6. PRODUCT COMMENTS Table
create table product_comments (
    id uuid primary key default gen_random_uuid(),
    product_id uuid not null references products(id) on delete cascade,
    user_id uuid not null references profiles(id) on delete cascade,
    parent_comment_id uuid references product_comments(id) on delete cascade,
    content text not null,
    status text default 'approved' check (status in ('approved', 'moderated', 'reported')),
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 7. PRODUCT SAVES Table (Favorites)
create table product_saves (
    user_id uuid not null references profiles(id) on delete cascade,
    product_id uuid not null references products(id) on delete cascade,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    primary key (user_id, product_id)
);

-- 8. PRODUCT REPORTS Table
create table product_reports (
    id uuid primary key default gen_random_uuid(),
    product_id uuid not null references products(id) on delete cascade,
    reporter_id uuid references profiles(id) on delete set null,
    reason text not null,
    description text,
    status text default 'pending' check (status in ('pending', 'under_review', 'resolved', 'dismissed')),
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 9. JOBS Table
create table jobs (
    id uuid primary key default gen_random_uuid(),
    poster_id uuid not null references profiles(id) on delete cascade,
    title text not null,
    company_name text not null,
    description text not null,
    requirements text,
    location_country varchar(10) default 'US' not null,
    location_city text not null,
    salary_min numeric(12, 2) check (salary_min >= 0),
    salary_max numeric(12, 2) check (salary_max >= 0),
    currency_code varchar(10) default 'USD' not null,
    job_type text not null check (job_type in ('full_time', 'part_time', 'contract', 'freelance', 'internship', 'remote')),
    application_method text not null, -- URL or email or contact
    status text default 'active' check (status in ('active', 'inactive', 'closed')),
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 10. CHATS Table (Room/Conversation identifier)
create table chats (
    id uuid primary key default gen_random_uuid(),
    product_id uuid references products(id) on delete set null,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 11. CHAT PARTICIPANTS Table
create table chat_participants (
    chat_id uuid not null references chats(id) on delete cascade,
    user_id uuid not null references profiles(id) on delete cascade,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    primary key (chat_id, user_id)
);

-- 12. MESSAGES Table
create table messages (
    id uuid primary key default gen_random_uuid(),
    chat_id uuid not null references chats(id) on delete cascade,
    sender_id uuid not null references profiles(id) on delete cascade,
    content text not null,
    message_type text default 'text' check (message_type in ('text', 'image', 'system')),
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    read_at timestamp with time zone
);

-- 13. AUTH DEVICES Table (Device fingerprint tracking)
create table auth_devices (
    id uuid primary key default gen_random_uuid(),
    user_id uuid references profiles(id) on delete cascade,
    device_fingerprint_hash text not null,
    install_id text,
    platform text default 'android',
    device_name text,
    app_version text,
    first_seen_ip_hash text,
    last_seen_ip_hash text,
    first_seen_at timestamp with time zone default timezone('utc'::text, now()) not null,
    last_seen_at timestamp with time zone default timezone('utc'::text, now()) not null,
    trusted boolean default false,
    verification_required boolean default false,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 14. SIGNUP DEVICE LIMITS / tracking accounts per fingerprint
create table signup_device_limits (
    id uuid primary key default gen_random_uuid(),
    device_fingerprint_hash text unique not null,
    account_count integer default 0 not null,
    last_signup_at timestamp with time zone,
    blocked boolean default false not null,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 15. AUTH EVENTS Table (Audit logs)
create table auth_events (
    id uuid primary key default gen_random_uuid(),
    user_id uuid,
    email text,
    event_type text not null, -- signup_started, login_success, etc.
    ip_hash text,
    device_fingerprint_hash text,
    metadata jsonb,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

-- 16. OTP RATE LIMITS
create table otp_rate_limits (
    id uuid primary key default gen_random_uuid(),
    email text not null,
    action_type text not null, -- signup_verify, resend_otp, login_otp
    window_key text not null, -- composite timestamp/IP
    attempts integer default 1 not null,
    last_attempt_at timestamp with time zone default timezone('utc'::text, now()) not null,
    blocked_until timestamp with time zone
);

-- 17. EXCHANGE RATES Table
create table exchange_rates (
    id uuid primary key default gen_random_uuid(),
    from_currency varchar(10) not null,
    to_currency varchar(10) not null,
    rate numeric(14, 6) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null,
    unique (from_currency, to_currency)
);


-- ============================================================================
-- SEED DATA & LOOKUPS
-- ============================================================================

-- Categories
insert into categories (name, slug, icon) colors values 
('Electronics & Mobile', 'electronics', 'devices'),
('Vehicles & Cars', 'vehicles', 'directions_car'),
('Properties & Renting', 'properties', 'home_work'),
('Jobs & Careers', 'jobs', 'work'),
('Fashion & Beauty', 'fashion', 'face'),
('Home & Garden', 'home-garden', 'shopping_bag'),
('Services & Utilities', 'services', 'build');

-- Exchange Rates (relative to USD)
insert into exchange_rates (from_currency, to_currency, rate) values
('USD', 'USD', 1.000000),
('USD', 'EUR', 0.920000),
('USD', 'GBP', 0.790000),
('USD', 'NGN', 1450.000000),
('USD', 'KES', 130.000000),
('USD', 'INR', 83.500000),
('USD', 'CAD', 1.370000),
('USD', 'AUD', 1.510000),

-- Inverse rates
('EUR', 'USD', 1.086956),
('GBP', 'USD', 1.265822),
('NGN', 'USD', 0.000690),
('KES', 'USD', 0.007692),
('INR', 'USD', 0.011976),
('CAD', 'USD', 0.729927),
('AUD', 'USD', 0.662252)
on conflict (from_currency, to_currency) do update set rate = excluded.rate;


-- ============================================================================
-- TRIGGERS & FUNCTIONS
-- ============================================================================

-- Auto profile creation trigger from Supabase Auth
create or replace function public.handle_new_user()
returns trigger as $$
begin
  insert into public.profiles (id, email, username, full_name, avatar_url, preferred_currency)
  values (
    new.id,
    new.email,
    substring(new.email from '(.*)@'),
    new.raw_user_meta_data->>'full_name',
    new.raw_user_meta_data->>'avatar_url',
    coalesce(new.raw_user_meta_data->>'preferred_currency', 'USD')
  );
  return new;
end;
$$ language plpgsql security definer;

create or replace trigger on_auth_user_created
  after insert on auth.users
  for each row execute procedure public.handle_new_user();


-- ============================================================================
-- ROW LEVEL SECURITY (RLS) POLICIES
-- ============================================================================

-- Enable RLS on all tables
alter table profiles enable row level security;
alter table shops enable row level security;
alter table categories enable row level security;
alter table products enable row level security;
alter table product_images enable row level security;
alter table product_comments enable row level security;
alter table product_saves enable row level security;
alter table product_reports enable row level security;
alter table jobs enable row level security;
alter table chats enable row level security;
alter table chat_participants enable row level security;
alter table messages enable row level security;
alter table auth_devices enable row level security;
alter table signup_device_limits enable row level security;
alter table auth_events enable row level security;
alter table otp_rate_limits enable row level security;
alter table exchange_rates enable row level security;

-- 1. Profiles is readable by anyone; editable only by owner.
create policy "Profiles are viewable by anyone" on profiles
    for select using (true);
create policy "Users can update their own profile" on profiles
    for update using (auth.uid() = id);

-- 2. Shops are viewable by anyone; owner can manage.
create policy "Shops are viewable by anyone" on shops
    for select using (true);
create policy "Users can manage their own shop" on shops
    for all using (auth.uid() = owner_id);

-- 3. Categories are read-only for public.
create policy "Categories are viewable by anyone" on categories
    for select using (true);

-- 4. Products read-only for public (active status only, unless seller owns).
create policy "Active products are visible to public" on products
    for select using (status = 'active' or auth.uid() = seller_id);
create policy "Users can modify their own products" on products
    for all using (auth.uid() = seller_id);

-- 5. Product images.
create policy "Images are public" on product_images
    for select using (true);
create policy "Users can upload/delete images of their own product" on product_images
    for all using (
        exists (
            select 1 from products 
            where products.id = product_id and products.seller_id = auth.uid()
        )
    );

-- 6. Product comments: anyone can active comment, authenticated can insert, user can delete.
create policy "Comments are public" on product_comments
    for select using (status = 'approved');
create policy "Auth users can post comments" on product_comments
    for insert with check (auth.role() = 'authenticated');
create policy "Users can delete own comments" on product_comments
    for delete using (auth.uid() = user_id);

-- 7. Product saves (favorites).
create policy "Saves are local to own user" on product_saves
    for all using (auth.uid() = user_id);

-- 8. Product reports: insert for authenticated, read for admin only (or none).
create policy "Auth users can report listings" on product_reports
    for insert with check (auth.role() = 'authenticated');

-- 9. Jobs table.
create policy "Active jobs visible to public" on jobs
    for select using (status = 'active' or auth.uid() = poster_id);
create policy "Posters can modify/delete own jobs" on jobs
    for all using (auth.uid() = poster_id);

-- 10. Chats: only participants can view/create chats.
create policy "Users can see chats they are in" on chats
    for select using (
        exists (
            select 1 from chat_participants
            where chat_participants.chat_id = id and chat_participants.user_id = auth.uid()
        )
    );
create policy "Users can start chats" on chats
    for insert with check (auth.role() = 'authenticated');

-- 11. Chat participants.
create policy "Participants are visible to members" on chat_participants
    for select using (
        exists (
            select 1 from chat_participants as cp
            where cp.chat_id = chat_id and cp.user_id = auth.uid()
        )
    );
create policy "Users can join chats they started" on chat_participants
    for insert with check (auth.role() = 'authenticated');

-- 12. Messages.
create policy "Messages are visible to participants" on messages
    for select using (
        exists (
            select 1 from chat_participants
            where chat_participants.chat_id = chat_id and chat_participants.user_id = auth.uid()
        )
    );
create policy "Participants can send messages" on messages
    for insert with check (
        auth.uid() = sender_id and exists (
            select 1 from chat_participants
            where chat_participants.chat_id = chat_id and chat_participants.user_id = auth.uid()
        )
    );

-- 13. Security configurations readability
create policy "Exchange rates are public" on exchange_rates
    for select using (true);
create policy "Device rules readable by owner" on auth_devices
    for select using (auth.uid() = user_id);
create policy "Device limits viewable by limit owner" on signup_device_limits
    for select using (true);


-- ============================================================================
-- 14. EXT PROFILE, REWARDS, REFERRALS, AND PROMO CODES
-- ============================================================================

create table user_achievements (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references profiles(id) on delete cascade,
    achievement_key text not null,
    title text not null,
    description text not null,
    progress_current integer default 0,
    progress_target integer,
    unlocked boolean default false,
    unlocked_at timestamp with time zone,
    reward_type text,
    reward_value jsonb,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null,
    unique(user_id, achievement_key)
);

create table referral_codes (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references profiles(id) on delete cascade unique,
    code text not null unique,
    is_active boolean default true,
    max_uses integer,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

create table referrals (
    id uuid primary key default gen_random_uuid(),
    inviter_user_id uuid not null references profiles(id) on delete cascade,
    invitee_email text not null,
    referral_code text,
    referral_token text,
    invited_user_id uuid references profiles(id) on delete set null,
    status text not null default 'pending', -- pending, email_sent, registered, qualified, rewarded, expired
    email_sent_at timestamp with time zone,
    clicked_at timestamp with time zone,
    registered_at timestamp with time zone,
    qualified_at timestamp with time zone,
    rewarded_at timestamp with time zone,
    metadata jsonb default '{}'::jsonb,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null,
    unique(inviter_user_id, invitee_email)
);

create table reward_wallets (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references profiles(id) on delete cascade unique,
    boost_credits integer default 0,
    featured_listing_credits integer default 0,
    promo_credit_balance numeric(12,2) default 0.00,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

create table reward_transactions (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references profiles(id) on delete cascade,
    source_type text not null, -- referral_reward, promo_code, admin_grant, achievement_unlock
    reward_type text not null, -- boost_credit, featured_credit, promo_credit
    amount numeric(12,2) not null,
    reference_id uuid,
    description text,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null
);

create table promo_codes (
    id uuid primary key default gen_random_uuid(),
    code text not null unique,
    description text,
    reward_type text not null, -- free_boost, featured_listing, discount
    reward_value jsonb default '{}'::jsonb not null,
    is_active boolean default true,
    starts_at timestamp with time zone,
    expires_at timestamp with time zone,
    max_total_uses integer,
    max_uses_per_user integer,
    created_by uuid references profiles(id) on delete set null,
    created_at timestamp with time zone default timezone('utc'::text, now()) not null,
    updated_at timestamp with time zone default timezone('utc'::text, now()) not null
);

create table user_promo_codes (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references profiles(id) on delete cascade,
    promo_code_id uuid not null references promo_codes(id) on delete cascade,
    status text not null default 'assigned', -- assigned, redeemed, expired
    assigned_at timestamp with time zone default timezone('utc'::text, now()) not null,
    redeemed_at timestamp with time zone,
    expires_at timestamp with time zone,
    metadata jsonb default '{}'::jsonb,
    unique(user_id, promo_code_id)
);

create table invite_email_logs (
    id uuid primary key default gen_random_uuid(),
    inviter_user_id uuid not null references profiles(id) on delete cascade,
    invitee_email text not null,
    status text not null,
    sent_at timestamp with time zone default timezone('utc'::text, now()) not null,
    provider_response jsonb
);

-- RLS policies for new tables
alter table user_achievements enable row level security;
alter table referral_codes enable row level security;
alter table referrals enable row level security;
alter table reward_wallets enable row level security;
alter table reward_transactions enable row level security;
alter table promo_codes enable row level security;
alter table user_promo_codes enable row level security;
alter table invite_email_logs enable row level security;

create policy "Users can see own achievements" on user_achievements for all using (auth.uid() = user_id);
create policy "Users can see/create own referral codes" on referral_codes for all using (auth.uid() = user_id);
create policy "Users can see own referrals" on referrals for all using (auth.uid() = inviter_user_id or auth.uid() = invited_user_id);
create policy "Users can see own wallet" on reward_wallets for all using (auth.uid() = user_id);
create policy "Users can see own reward transactions" on reward_transactions for all using (auth.uid() = user_id);
create policy "Promo codes are visible to anyone authenticated" on promo_codes for select using (auth.role() = 'authenticated');
create policy "Users can check/use own promo codes" on user_promo_codes for all using (auth.uid() = user_id);
create policy "Users can see own invite email logs" on invite_email_logs for select using (auth.uid() = inviter_user_id);
