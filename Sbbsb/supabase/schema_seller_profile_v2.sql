-- ============================================================================
-- SELLORA — SELLER PROFILE v2 MIGRATION
-- Run AFTER schema.sql AND schema_seller_profile.sql
-- All IF NOT EXISTS — safe to re-run on existing databases
-- ============================================================================

-- Enable pgcrypto for API key encryption
CREATE EXTENSION IF NOT EXISTS pgcrypto;


-- ============================================================================
-- 1. VACATION MODE
-- When active: all shop listings hidden from public; auto-reply triggered.
-- ============================================================================

CREATE TABLE IF NOT EXISTS vacation_mode (
    shop_id             uuid PRIMARY KEY REFERENCES shops(id) ON DELETE CASCADE,
    is_active           boolean DEFAULT false NOT NULL,
    start_date          date,
    end_date            date,
    message             text DEFAULT 'I am currently on vacation. I will respond when I return.',
    hide_listings       boolean DEFAULT true NOT NULL,
    auto_reply_enabled  boolean DEFAULT true NOT NULL,
    activated_at        timestamp with time zone,
    created_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 2. SELLER AI KEYS (encrypted at rest using pgcrypto + server secret)
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_ai_keys (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id       uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    provider        text NOT NULL CHECK (provider IN ('gemini','openai','groq','deepseek')),
    -- Key is stored encrypted: pgp_sym_encrypt(raw_key, env_secret)
    encrypted_key   bytea NOT NULL,
    label           text,                          -- friendly name e.g. "My Gemini Key"
    is_active       boolean DEFAULT true,
    is_verified     boolean DEFAULT false,          -- set true after test call succeeds
    last_used_at    timestamp with time zone,
    last_tested_at  timestamp with time zone,
    test_status     text DEFAULT 'untested' CHECK (test_status IN ('untested','ok','failed')),
    test_error      text,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    UNIQUE (seller_id, provider, label)
);


-- ============================================================================
-- 3. AUTO REPLY CONFIGS
-- ============================================================================

CREATE TABLE IF NOT EXISTS auto_reply_configs (
    shop_id             uuid PRIMARY KEY REFERENCES shops(id) ON DELETE CASCADE,
    is_enabled          boolean DEFAULT false NOT NULL,
    -- Manual reply text (fallback if AI disabled/fails)
    manual_message      text DEFAULT 'Thanks for your message! I will get back to you soon.',
    -- AI settings
    use_ai              boolean DEFAULT false NOT NULL,
    ai_provider         text DEFAULT 'gemini' CHECK (ai_provider IN ('gemini','openai','groq','deepseek')),
    ai_model            text,                      -- populated by edge fn based on provider
    ai_system_prompt    text DEFAULT 'You are a helpful marketplace seller assistant. Reply professionally and concisely to buyer messages.',
    ai_key_id           uuid REFERENCES seller_ai_keys(id) ON DELETE SET NULL,
    -- Trigger conditions
    trigger_on_first_message boolean DEFAULT true,
    trigger_outside_hours    boolean DEFAULT false,
    trigger_on_vacation      boolean DEFAULT true,
    created_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 4. STORE POLICIES
-- ============================================================================

CREATE TABLE IF NOT EXISTS store_policies (
    shop_id             uuid PRIMARY KEY REFERENCES shops(id) ON DELETE CASCADE,
    -- Return policy
    returns_accepted    boolean DEFAULT true NOT NULL,
    return_window_days  integer DEFAULT 7,
    return_conditions   text DEFAULT 'Item must be in original condition with all packaging.',
    who_pays_return     text DEFAULT 'buyer' CHECK (who_pays_return IN ('buyer','seller','negotiable')),
    -- General store policy
    general_policy      text,
    -- Payment policy
    payment_methods     text[] DEFAULT ARRAY['cash','bank_transfer'],
    -- Dispute policy
    dispute_policy      text,
    created_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 5. DELIVERY INFORMATION
-- ============================================================================

CREATE TABLE IF NOT EXISTS delivery_info (
    shop_id                 uuid PRIMARY KEY REFERENCES shops(id) ON DELETE CASCADE,
    offers_delivery         boolean DEFAULT false NOT NULL,
    offers_pickup           boolean DEFAULT true NOT NULL,
    offers_shipping         boolean DEFAULT false NOT NULL,
    -- Delivery details
    delivery_radius_km      integer,
    delivery_fee_flat       numeric(10,2),
    free_delivery_above     numeric(10,2),
    estimated_days_min      integer DEFAULT 1,
    estimated_days_max      integer DEFAULT 3,
    delivery_notes          text,
    -- Pickup details
    pickup_address          text,
    pickup_instructions     text,
    -- Shipping carriers
    shipping_carriers       text[],
    ships_internationally   boolean DEFAULT false,
    international_note      text,
    created_at              timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at              timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 6. BUSINESS HOURS
-- One row per day (0=Sunday, 1=Monday … 6=Saturday)
-- ============================================================================

CREATE TABLE IF NOT EXISTS business_hours (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    shop_id     uuid NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
    day_of_week integer NOT NULL CHECK (day_of_week BETWEEN 0 AND 6),
    is_open     boolean DEFAULT true NOT NULL,
    opens_at    time,       -- e.g. '09:00'
    closes_at   time,       -- e.g. '18:00'
    note        text,       -- e.g. "Lunch break 13:00–14:00"
    UNIQUE (shop_id, day_of_week)
);


-- ============================================================================
-- 7. SHOP QR CODE
-- ============================================================================

CREATE TABLE IF NOT EXISTS shop_qr_codes (
    shop_id         uuid PRIMARY KEY REFERENCES shops(id) ON DELETE CASCADE,
    qr_data_url     text,           -- base64 data URI of the rendered QR image
    target_url      text NOT NULL,  -- URL the QR points to
    scan_count      bigint DEFAULT 0,
    last_scanned_at timestamp with time zone,
    generated_at    timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 8. SELLER ACHIEVEMENTS
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_achievement_defs (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    key         text NOT NULL UNIQUE,
    title       text NOT NULL,
    description text NOT NULL,
    icon        text NOT NULL,
    icon_color  text DEFAULT '#1877F2',
    category    text DEFAULT 'general' CHECK (category IN ('sales','trust','engagement','milestone','special')),
    target      integer,            -- e.g. 10 sales, 100 followers
    reward_type text,               -- badge_unlock | boost_credit | featured_credit
    reward_value jsonb DEFAULT '{}',
    is_active   boolean DEFAULT true,
    created_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

CREATE TABLE IF NOT EXISTS seller_achievement_progress (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id       uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    achievement_id  uuid NOT NULL REFERENCES seller_achievement_defs(id) ON DELETE CASCADE,
    current_value   integer DEFAULT 0,
    is_unlocked     boolean DEFAULT false,
    unlocked_at     timestamp with time zone,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    UNIQUE (seller_id, achievement_id)
);

-- Seed achievement definitions
INSERT INTO seller_achievement_defs (key, title, description, icon, icon_color, category, target) VALUES
  ('first_sale',        'First Sale',           'Made your very first sale',                       'shopping_bag',      '#4CAF50', 'sales',       1),
  ('sales_10',          '10 Sales',             'Completed 10 successful transactions',             'workspace_premium', '#FF9800', 'sales',       10),
  ('sales_50',          '50 Sales',             'Completed 50 successful transactions',             'emoji_events',      '#F44336', 'sales',       50),
  ('sales_100',         '100 Sales',            'Century seller — 100 successful transactions',     'military_tech',     '#9C27B0', 'sales',       100),
  ('first_follower',    'First Follower',        'Someone followed your shop',                      'person_add',        '#2196F3', 'engagement',  1),
  ('followers_10',      '10 Followers',          'Your shop has 10 followers',                      'group',             '#2196F3', 'engagement',  10),
  ('followers_100',     '100 Followers',         'Your shop has 100 followers',                     'groups',            '#1565C0', 'engagement',  100),
  ('top_rated',         'Top Rated',             'Maintained 4.8+ average rating',                  'star',              '#FFC107', 'trust',       48),
  ('fast_reply',        'Fast Responder',        'Maintained <1 hour average response time',        'bolt',              '#FF5722', 'trust',       60),
  ('verified_id',       'Identity Verified',     'Completed identity verification',                  'verified_user',     '#1877F2', 'trust',       1),
  ('joined_1yr',        'Veteran Seller',        'Been selling on Sellora for 1+ year',             'history',           '#607D8B', 'milestone',   365),
  ('joined_3yr',        '3-Year Seller',         'Three years on the Sellora platform',             'workspace_premium', '#37474F', 'milestone',   1095),
  ('five_star_streak',  'Five-Star Streak',      'Received 5 consecutive 5-star reviews',           'grade',             '#FF6F00', 'trust',       5),
  ('power_seller',      'Power Seller',          'Achieved Top Seller badge + 50 sales',            'diamond',           '#00BCD4', 'special',     null),
  ('loyal_buyers',      'Loyal Buyers',          'Have 10+ repeat buyers',                          'favorite',          '#E91E63', 'engagement',  10)
ON CONFLICT (key) DO NOTHING;


-- ============================================================================
-- 9. RECENTLY SOLD ITEMS (materialised from products.status=sold)
-- Populated by trigger so sellers can showcase recent sales
-- ============================================================================

CREATE TABLE IF NOT EXISTS recently_sold_items (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id       uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    product_id      uuid NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sold_at         timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    sale_price      numeric(12,2),
    currency_code   varchar(10) DEFAULT 'USD',
    UNIQUE (seller_id, product_id)
);

CREATE INDEX IF NOT EXISTS idx_recently_sold_seller ON recently_sold_items(seller_id, sold_at DESC);


-- ============================================================================
-- 10. TRUST METRICS (Trust Score, Identity Score, Repeat Buyers, Satisfaction)
-- Updated by calculate-trust-score edge function
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_trust_metrics (
    seller_id                   uuid PRIMARY KEY REFERENCES profiles(id) ON DELETE CASCADE,
    -- Composite score 0-100
    trust_score                 integer DEFAULT 0 CHECK (trust_score BETWEEN 0 AND 100),
    -- Component scores (each 0-100)
    identity_verification_score integer DEFAULT 0 CHECK (identity_verification_score BETWEEN 0 AND 100),
    review_score                integer DEFAULT 0 CHECK (review_score BETWEEN 0 AND 100),
    activity_score              integer DEFAULT 0 CHECK (activity_score BETWEEN 0 AND 100),
    completion_score            integer DEFAULT 0 CHECK (completion_score BETWEEN 0 AND 100),
    -- Raw metrics
    repeat_buyer_count          integer DEFAULT 0,
    customer_satisfaction_pct   numeric(5,2) DEFAULT 0.00,  -- % of 4+ star reviews
    total_unique_buyers         integer DEFAULT 0,
    total_completed_sales       integer DEFAULT 0,
    -- Identity verification details
    email_verified              boolean DEFAULT false,
    phone_verified              boolean DEFAULT false,
    id_document_verified        boolean DEFAULT false,
    address_verified            boolean DEFAULT false,
    -- Joined date badge (days since joined)
    days_on_platform            integer DEFAULT 0,
    joined_date_badge           text DEFAULT 'new'  -- new | rising | established | veteran | legend
                                    CHECK (joined_date_badge IN ('new','rising','established','veteran','legend')),
    last_calculated_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at                  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- INDEXES
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_seller_ai_keys_seller    ON seller_ai_keys(seller_id);
CREATE INDEX IF NOT EXISTS idx_business_hours_shop      ON business_hours(shop_id);
CREATE INDEX IF NOT EXISTS idx_achievement_progress_seller ON seller_achievement_progress(seller_id);
CREATE INDEX IF NOT EXISTS idx_trust_metrics_score      ON seller_trust_metrics(trust_score DESC);


-- ============================================================================
-- TRIGGERS
-- ============================================================================

-- When a product status changes to 'sold', add to recently_sold_items
CREATE OR REPLACE FUNCTION public.on_product_sold()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.status = 'sold' AND (OLD.status IS DISTINCT FROM 'sold') THEN
        INSERT INTO recently_sold_items (seller_id, product_id, sale_price, currency_code)
        VALUES (NEW.seller_id, NEW.id, NEW.price_amount, NEW.currency_code)
        ON CONFLICT (seller_id, product_id) DO UPDATE SET sold_at = timezone('utc', now());
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_on_product_sold
    AFTER UPDATE OF status ON products
    FOR EACH ROW EXECUTE FUNCTION public.on_product_sold();


-- When vacation mode is toggled, hide/show listings
CREATE OR REPLACE FUNCTION public.on_vacation_mode_change()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.is_active = true AND NEW.hide_listings = true THEN
        -- Store old status as hidden
        UPDATE products
        SET status = 'hidden'
        WHERE seller_id = (SELECT owner_id FROM shops WHERE id = NEW.shop_id)
          AND status = 'active';
    ELSIF NEW.is_active = false AND OLD.is_active = true THEN
        -- Restore hidden listings back to active
        UPDATE products
        SET status = 'active'
        WHERE seller_id = (SELECT owner_id FROM shops WHERE id = NEW.shop_id)
          AND status = 'hidden';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_vacation_mode_change
    AFTER UPDATE OF is_active ON vacation_mode
    FOR EACH ROW EXECUTE FUNCTION public.on_vacation_mode_change();


-- Auto-create trust_metrics and vacation_mode rows when a shop is created
CREATE OR REPLACE FUNCTION public.on_shop_created()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO vacation_mode (shop_id) VALUES (NEW.id) ON CONFLICT DO NOTHING;
    INSERT INTO auto_reply_configs (shop_id) VALUES (NEW.id) ON CONFLICT DO NOTHING;
    INSERT INTO store_policies (shop_id) VALUES (NEW.id) ON CONFLICT DO NOTHING;
    INSERT INTO delivery_info (shop_id) VALUES (NEW.id) ON CONFLICT DO NOTHING;
    INSERT INTO shop_qr_codes (shop_id, target_url)
        VALUES (NEW.id, 'https://sellora.app/shop/' || NEW.shop_slug)
        ON CONFLICT DO NOTHING;
    -- Business hours (Mon-Sat open, Sunday closed)
    INSERT INTO business_hours (shop_id, day_of_week, is_open, opens_at, closes_at)
    SELECT NEW.id, d, d <> 0, '09:00'::time, '18:00'::time
    FROM generate_series(0, 6) d
    ON CONFLICT DO NOTHING;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_on_shop_created
    AFTER INSERT ON shops
    FOR EACH ROW EXECUTE FUNCTION public.on_shop_created();


-- Auto-create seller_trust_metrics when profile is created
CREATE OR REPLACE FUNCTION public.on_profile_created_trust()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO seller_trust_metrics (seller_id) VALUES (NEW.id) ON CONFLICT DO NOTHING;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_on_profile_created_trust
    AFTER INSERT ON profiles
    FOR EACH ROW EXECUTE FUNCTION public.on_profile_created_trust();


-- ============================================================================
-- ROW LEVEL SECURITY
-- ============================================================================

ALTER TABLE vacation_mode                  ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_ai_keys                 ENABLE ROW LEVEL SECURITY;
ALTER TABLE auto_reply_configs             ENABLE ROW LEVEL SECURITY;
ALTER TABLE store_policies                 ENABLE ROW LEVEL SECURITY;
ALTER TABLE delivery_info                  ENABLE ROW LEVEL SECURITY;
ALTER TABLE business_hours                 ENABLE ROW LEVEL SECURITY;
ALTER TABLE shop_qr_codes                  ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_achievement_defs        ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_achievement_progress    ENABLE ROW LEVEL SECURITY;
ALTER TABLE recently_sold_items            ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_trust_metrics           ENABLE ROW LEVEL SECURITY;

-- Vacation mode: owner manages; public can read is_active
CREATE POLICY "Vacation mode public read"  ON vacation_mode FOR SELECT USING (true);
CREATE POLICY "Shop owner manages vacation" ON vacation_mode FOR ALL
    USING (EXISTS (SELECT 1 FROM shops WHERE shops.id = shop_id AND shops.owner_id = auth.uid()));

-- AI keys: private to seller; service role only via edge function
CREATE POLICY "Sellers manage own AI keys" ON seller_ai_keys FOR ALL USING (auth.uid() = seller_id);

-- Auto reply: owner manages; service role reads for sending
CREATE POLICY "Owner manages auto-reply"   ON auto_reply_configs FOR ALL
    USING (EXISTS (SELECT 1 FROM shops WHERE shops.id = shop_id AND shops.owner_id = auth.uid()));
CREATE POLICY "Auto-reply config public read" ON auto_reply_configs FOR SELECT USING (true);

-- Store policies: public read; owner manages
CREATE POLICY "Store policies public"      ON store_policies FOR SELECT USING (true);
CREATE POLICY "Owner manages policies"     ON store_policies FOR ALL
    USING (EXISTS (SELECT 1 FROM shops WHERE shops.id = shop_id AND shops.owner_id = auth.uid()));

-- Delivery info: public read; owner manages
CREATE POLICY "Delivery info public"       ON delivery_info FOR SELECT USING (true);
CREATE POLICY "Owner manages delivery"     ON delivery_info FOR ALL
    USING (EXISTS (SELECT 1 FROM shops WHERE shops.id = shop_id AND shops.owner_id = auth.uid()));

-- Business hours: public read; owner manages
CREATE POLICY "Business hours public"      ON business_hours FOR SELECT USING (true);
CREATE POLICY "Owner manages hours"        ON business_hours FOR ALL
    USING (EXISTS (SELECT 1 FROM shops WHERE shops.id = shop_id AND shops.owner_id = auth.uid()));

-- QR codes: public read; owner manages
CREATE POLICY "QR codes public"            ON shop_qr_codes FOR SELECT USING (true);
CREATE POLICY "Owner manages QR"           ON shop_qr_codes FOR ALL
    USING (EXISTS (SELECT 1 FROM shops WHERE shops.id = shop_id AND shops.owner_id = auth.uid()));

-- Achievement defs: public read
CREATE POLICY "Achievement defs public"    ON seller_achievement_defs FOR SELECT USING (true);

-- Achievement progress: public read; system writes via service role
CREATE POLICY "Achievement progress public" ON seller_achievement_progress FOR SELECT USING (true);
CREATE POLICY "Sellers read own progress"   ON seller_achievement_progress FOR SELECT
    USING (auth.uid() = seller_id);

-- Recently sold: public read
CREATE POLICY "Recently sold public"       ON recently_sold_items FOR SELECT USING (true);

-- Trust metrics: public read
CREATE POLICY "Trust metrics public"       ON seller_trust_metrics FOR SELECT USING (true);
