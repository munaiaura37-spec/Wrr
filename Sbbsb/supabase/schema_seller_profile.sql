-- ============================================================================
-- SELLORA — SELLER PROFILE FEATURE MIGRATION
-- Run this AFTER the base schema.sql
-- Source of truth: Supabase PostgreSQL
-- ============================================================================

-- ============================================================================
-- EXTEND EXISTING TABLES
-- ============================================================================

-- Extend profiles table with seller identity & presence fields
ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS cover_url          text,
    ADD COLUMN IF NOT EXISTS last_active_at     timestamp with time zone,
    ADD COLUMN IF NOT EXISTS is_online          boolean DEFAULT false,
    ADD COLUMN IF NOT EXISTS latitude           double precision,
    ADD COLUMN IF NOT EXISTS longitude          double precision,
    ADD COLUMN IF NOT EXISTS region             text,
    ADD COLUMN IF NOT EXISTS phone_number       text,
    ADD COLUMN IF NOT EXISTS is_suspended       boolean DEFAULT false;

-- Extend shops table with business & performance fields
ALTER TABLE shops
    ADD COLUMN IF NOT EXISTS business_name              text,
    ADD COLUMN IF NOT EXISTS business_category          text,
    ADD COLUMN IF NOT EXISTS business_registration_no   text,
    ADD COLUMN IF NOT EXISTS region                     text,
    ADD COLUMN IF NOT EXISTS latitude                   double precision,
    ADD COLUMN IF NOT EXISTS longitude                  double precision,
    ADD COLUMN IF NOT EXISTS is_verified                boolean DEFAULT false,
    ADD COLUMN IF NOT EXISTS verification_type          text DEFAULT 'none'
                                CHECK (verification_type IN ('none','blue','gold','business')),
    ADD COLUMN IF NOT EXISTS successful_transactions    integer DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_followers            integer DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_following            integer DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_views                bigint DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_saves                integer DEFAULT 0,
    ADD COLUMN IF NOT EXISTS years_on_platform          integer DEFAULT 0;

-- Extend products table with view tracking & featured flag
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS view_count     bigint DEFAULT 0,
    ADD COLUMN IF NOT EXISTS is_featured    boolean DEFAULT false,
    ADD COLUMN IF NOT EXISTS featured_at    timestamp with time zone;


-- ============================================================================
-- 1. SELLER BADGES (definition table)
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_badges (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    key         text NOT NULL UNIQUE,
    name        text NOT NULL,
    description text,
    -- icon_type: 'material' | 'emoji' | 'url'
    icon_type   text NOT NULL DEFAULT 'material',
    icon        text NOT NULL,
    icon_url    text,
    color_hex   text DEFAULT '#1877F2',
    badge_tier  text DEFAULT 'standard'
                    CHECK (badge_tier IN ('standard','premium','special')),
    criteria    jsonb DEFAULT '{}'::jsonb,
    is_active   boolean DEFAULT true,
    created_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- Seed the 7 badge definitions
INSERT INTO seller_badges (key, name, description, icon_type, icon, color_hex, badge_tier) VALUES
  ('verified_seller',  'Verified Seller',  'Identity has been verified by Sellora',               'material', 'verified',        '#1877F2', 'standard'),
  ('top_seller',       'Top Seller',       'Consistently high sales and great reviews',            'material', 'workspace_premium','#F4B400', 'premium'),
  ('trusted_seller',   'Trusted Seller',   'Long track record with zero serious disputes',         'material', 'shield',           '#34A853', 'standard'),
  ('fast_responder',   'Fast Responder',   'Replies to buyers within 1 hour on average',           'material', 'bolt',             '#FF6D00', 'standard'),
  ('top_rated',        'Top Rated Seller', 'Maintains a 4.8+ rating across 50+ reviews',           'material', 'star',             '#FBBC04', 'premium'),
  ('new_seller',       'New Seller',       'Recently joined the Sellora community',                'material', 'fiber_new',        '#9C27B0', 'standard'),
  ('premium_seller',   'Premium Seller',   'Subscribed to Sellora Premium for advanced features',  'material', 'diamond',          '#00BCD4', 'special')
ON CONFLICT (key) DO NOTHING;


-- ============================================================================
-- 2. SELLER BADGE ASSIGNMENTS
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_badge_assignments (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id   uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    badge_id    uuid NOT NULL REFERENCES seller_badges(id) ON DELETE CASCADE,
    granted_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    expires_at  timestamp with time zone,
    granted_by  uuid REFERENCES profiles(id) ON DELETE SET NULL,
    is_active   boolean DEFAULT true,
    UNIQUE (seller_id, badge_id)
);


-- ============================================================================
-- 3. SELLER FOLLOWS
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_follows (
    follower_id uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    seller_id   uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    created_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    PRIMARY KEY (follower_id, seller_id),
    CHECK (follower_id <> seller_id)
);


-- ============================================================================
-- 4. SELLER FAVORITES (bookmark a seller)
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_favorites (
    user_id     uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    seller_id   uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    created_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    PRIMARY KEY (user_id, seller_id),
    CHECK (user_id <> seller_id)
);


-- ============================================================================
-- 5. SELLER BLOCKS
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_blocks (
    blocker_id  uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    blocked_id  uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    reason      text,
    created_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    PRIMARY KEY (blocker_id, blocked_id),
    CHECK (blocker_id <> blocked_id)
);


-- ============================================================================
-- 6. SELLER REPORTS
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_reports (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id         uuid REFERENCES profiles(id) ON DELETE SET NULL,
    reported_seller_id  uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    reason              text NOT NULL
                            CHECK (reason IN ('spam','fake_listing','inappropriate','scam','counterfeit','harassment','other')),
    description         text,
    status              text DEFAULT 'pending'
                            CHECK (status IN ('pending','under_review','resolved','dismissed')),
    resolved_by         uuid REFERENCES profiles(id) ON DELETE SET NULL,
    resolved_at         timestamp with time zone,
    created_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 7. SELLER SUSPENSIONS
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_suspensions (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id       uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    reason          text NOT NULL,
    suspended_by    uuid REFERENCES profiles(id) ON DELETE SET NULL,
    suspended_at    timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    expires_at      timestamp with time zone,
    is_permanent    boolean DEFAULT false,
    lifted_at       timestamp with time zone,
    lifted_by       uuid REFERENCES profiles(id) ON DELETE SET NULL,
    notes           text
);


-- ============================================================================
-- 8. REVIEWS
-- ============================================================================

CREATE TABLE IF NOT EXISTS reviews (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reviewer_id         uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    seller_id           uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    product_id          uuid REFERENCES products(id) ON DELETE SET NULL,
    rating              integer NOT NULL CHECK (rating BETWEEN 1 AND 5),
    title               text,
    content             text,
    is_verified_purchase boolean DEFAULT false,
    helpful_count       integer DEFAULT 0,
    seller_reply        text,
    seller_replied_at   timestamp with time zone,
    status              text DEFAULT 'active'
                            CHECK (status IN ('active','moderated','deleted')),
    created_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    UNIQUE (reviewer_id, product_id)
);


-- ============================================================================
-- 9. REVIEW PHOTOS
-- ============================================================================

CREATE TABLE IF NOT EXISTS review_photos (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    review_id       uuid NOT NULL REFERENCES reviews(id) ON DELETE CASCADE,
    storage_path    text NOT NULL,
    sort_order      integer DEFAULT 0,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 10. REVIEW HELPFUL VOTES
-- ============================================================================

CREATE TABLE IF NOT EXISTS review_helpful_votes (
    voter_id    uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    review_id   uuid NOT NULL REFERENCES reviews(id) ON DELETE CASCADE,
    created_at  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    PRIMARY KEY (voter_id, review_id)
);


-- ============================================================================
-- 11. PRODUCT VIEWS
-- ============================================================================

CREATE TABLE IF NOT EXISTS product_views (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id  uuid NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    viewer_id   uuid REFERENCES profiles(id) ON DELETE SET NULL,
    session_id  text,
    viewed_at   timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- Index for fast per-product view aggregation
CREATE INDEX IF NOT EXISTS idx_product_views_product_id ON product_views(product_id);


-- ============================================================================
-- 12. SELLER PERFORMANCE (cached/aggregated stats, refreshed by trigger or job)
-- ============================================================================

CREATE TABLE IF NOT EXISTS seller_performance (
    seller_id                   uuid PRIMARY KEY REFERENCES profiles(id) ON DELETE CASCADE,
    avg_response_time_minutes   integer DEFAULT 0,
    response_rate_percent       numeric(5,2) DEFAULT 0.00,
    listings_approved_percent   numeric(5,2) DEFAULT 100.00,
    order_completion_percent    numeric(5,2) DEFAULT 100.00,
    cancellation_rate_percent   numeric(5,2) DEFAULT 0.00,
    total_reviews               integer DEFAULT 0,
    avg_rating                  numeric(3,2) DEFAULT 0.00,
    rating_5_count              integer DEFAULT 0,
    rating_4_count              integer DEFAULT 0,
    rating_3_count              integer DEFAULT 0,
    rating_2_count              integer DEFAULT 0,
    rating_1_count              integer DEFAULT 0,
    active_listings_count       integer DEFAULT 0,
    sold_listings_count         integer DEFAULT 0,
    total_product_views         bigint DEFAULT 0,
    updated_at                  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- 13. USER SETTINGS (notifications, privacy, display)
-- ============================================================================

CREATE TABLE IF NOT EXISTS user_settings (
    user_id                     uuid PRIMARY KEY REFERENCES profiles(id) ON DELETE CASCADE,
    -- Notifications
    notif_new_message           boolean DEFAULT true,
    notif_product_sold          boolean DEFAULT true,
    notif_new_follower          boolean DEFAULT true,
    notif_new_review            boolean DEFAULT true,
    notif_price_drop            boolean DEFAULT true,
    notif_order_update          boolean DEFAULT true,
    notif_promotions            boolean DEFAULT false,
    -- Privacy
    show_online_status          boolean DEFAULT true,
    show_last_active            boolean DEFAULT true,
    show_location               boolean DEFAULT true,
    allow_messages_from         text DEFAULT 'everyone'
                                    CHECK (allow_messages_from IN ('everyone','followers','none')),
    profile_visibility          text DEFAULT 'public'
                                    CHECK (profile_visibility IN ('public','private')),
    -- Display
    preferred_language          text DEFAULT 'en',
    preferred_theme             text DEFAULT 'system'
                                    CHECK (preferred_theme IN ('light','dark','system')),
    created_at                  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at                  timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);


-- ============================================================================
-- INDEXES
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_seller_badge_assignments_seller   ON seller_badge_assignments(seller_id);
CREATE INDEX IF NOT EXISTS idx_seller_follows_seller             ON seller_follows(seller_id);
CREATE INDEX IF NOT EXISTS idx_seller_follows_follower           ON seller_follows(follower_id);
CREATE INDEX IF NOT EXISTS idx_seller_favorites_user             ON seller_favorites(user_id);
CREATE INDEX IF NOT EXISTS idx_seller_favorites_seller           ON seller_favorites(seller_id);
CREATE INDEX IF NOT EXISTS idx_seller_blocks_blocker             ON seller_blocks(blocker_id);
CREATE INDEX IF NOT EXISTS idx_seller_blocks_blocked             ON seller_blocks(blocked_id);
CREATE INDEX IF NOT EXISTS idx_seller_reports_seller             ON seller_reports(reported_seller_id);
CREATE INDEX IF NOT EXISTS idx_seller_suspensions_seller         ON seller_suspensions(seller_id);
CREATE INDEX IF NOT EXISTS idx_reviews_seller                    ON reviews(seller_id);
CREATE INDEX IF NOT EXISTS idx_reviews_reviewer                  ON reviews(reviewer_id);
CREATE INDEX IF NOT EXISTS idx_reviews_product                   ON reviews(product_id);
CREATE INDEX IF NOT EXISTS idx_review_photos_review              ON review_photos(review_id);
CREATE INDEX IF NOT EXISTS idx_review_helpful_votes_review       ON review_helpful_votes(review_id);


-- ============================================================================
-- TRIGGERS — auto-update seller_performance on new review
-- ============================================================================

CREATE OR REPLACE FUNCTION public.refresh_seller_performance()
RETURNS TRIGGER AS $$
DECLARE
    v_seller_id uuid;
BEGIN
    v_seller_id := COALESCE(NEW.seller_id, OLD.seller_id);

    INSERT INTO seller_performance (
        seller_id,
        total_reviews,
        avg_rating,
        rating_5_count,
        rating_4_count,
        rating_3_count,
        rating_2_count,
        rating_1_count,
        updated_at
    )
    SELECT
        v_seller_id,
        COUNT(*)::integer,
        ROUND(AVG(rating)::numeric, 2),
        COUNT(*) FILTER (WHERE rating = 5)::integer,
        COUNT(*) FILTER (WHERE rating = 4)::integer,
        COUNT(*) FILTER (WHERE rating = 3)::integer,
        COUNT(*) FILTER (WHERE rating = 2)::integer,
        COUNT(*) FILTER (WHERE rating = 1)::integer,
        timezone('utc', now())
    FROM reviews
    WHERE seller_id = v_seller_id AND status = 'active'
    ON CONFLICT (seller_id) DO UPDATE SET
        total_reviews   = EXCLUDED.total_reviews,
        avg_rating      = EXCLUDED.avg_rating,
        rating_5_count  = EXCLUDED.rating_5_count,
        rating_4_count  = EXCLUDED.rating_4_count,
        rating_3_count  = EXCLUDED.rating_3_count,
        rating_2_count  = EXCLUDED.rating_2_count,
        rating_1_count  = EXCLUDED.rating_1_count,
        updated_at      = EXCLUDED.updated_at;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_refresh_seller_performance
    AFTER INSERT OR UPDATE OR DELETE ON reviews
    FOR EACH ROW EXECUTE FUNCTION public.refresh_seller_performance();


-- ============================================================================
-- TRIGGER — auto-create user_settings row on profile creation
-- ============================================================================

CREATE OR REPLACE FUNCTION public.handle_new_user_settings()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO user_settings (user_id) VALUES (NEW.id)
    ON CONFLICT (user_id) DO NOTHING;

    INSERT INTO seller_performance (seller_id) VALUES (NEW.id)
    ON CONFLICT (seller_id) DO NOTHING;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_new_user_settings
    AFTER INSERT ON profiles
    FOR EACH ROW EXECUTE FUNCTION public.handle_new_user_settings();


-- ============================================================================
-- TRIGGER — update helpful_count on review when votes change
-- ============================================================================

CREATE OR REPLACE FUNCTION public.update_review_helpful_count()
RETURNS TRIGGER AS $$
DECLARE
    v_review_id uuid;
BEGIN
    v_review_id := COALESCE(NEW.review_id, OLD.review_id);
    UPDATE reviews
    SET helpful_count = (
        SELECT COUNT(*) FROM review_helpful_votes WHERE review_id = v_review_id
    )
    WHERE id = v_review_id;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_update_helpful_count
    AFTER INSERT OR DELETE ON review_helpful_votes
    FOR EACH ROW EXECUTE FUNCTION public.update_review_helpful_count();


-- ============================================================================
-- TRIGGER — keep shop follower count in sync
-- ============================================================================

CREATE OR REPLACE FUNCTION public.sync_shop_follower_count()
RETURNS TRIGGER AS $$
DECLARE
    v_seller_id uuid;
BEGIN
    v_seller_id := COALESCE(NEW.seller_id, OLD.seller_id);
    UPDATE shops
    SET total_followers = (
        SELECT COUNT(*) FROM seller_follows WHERE seller_id = v_seller_id
    )
    WHERE owner_id = v_seller_id;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_sync_follower_count
    AFTER INSERT OR DELETE ON seller_follows
    FOR EACH ROW EXECUTE FUNCTION public.sync_shop_follower_count();


-- ============================================================================
-- ROW LEVEL SECURITY
-- ============================================================================

ALTER TABLE seller_badges              ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_badge_assignments   ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_follows             ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_favorites           ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_blocks              ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_reports             ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_suspensions         ENABLE ROW LEVEL SECURITY;
ALTER TABLE reviews                    ENABLE ROW LEVEL SECURITY;
ALTER TABLE review_photos              ENABLE ROW LEVEL SECURITY;
ALTER TABLE review_helpful_votes       ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_views              ENABLE ROW LEVEL SECURITY;
ALTER TABLE seller_performance         ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_settings              ENABLE ROW LEVEL SECURITY;

-- Badges: public read
CREATE POLICY "Badges are public"
    ON seller_badges FOR SELECT USING (true);

-- Badge assignments: public read
CREATE POLICY "Badge assignments are public"
    ON seller_badge_assignments FOR SELECT USING (true);

-- Follows: anyone authenticated can follow/unfollow; public can read follower counts
CREATE POLICY "Follows are public"
    ON seller_follows FOR SELECT USING (true);
CREATE POLICY "Auth users can follow sellers"
    ON seller_follows FOR INSERT WITH CHECK (auth.uid() = follower_id);
CREATE POLICY "Users can unfollow"
    ON seller_follows FOR DELETE USING (auth.uid() = follower_id);

-- Favorites: owner only
CREATE POLICY "Users manage own favorites"
    ON seller_favorites FOR ALL USING (auth.uid() = user_id);

-- Blocks: private to blocker
CREATE POLICY "Users manage own blocks"
    ON seller_blocks FOR ALL USING (auth.uid() = blocker_id);

-- Seller reports: insert only for authenticated, no read for users
CREATE POLICY "Auth users can submit seller reports"
    ON seller_reports FOR INSERT WITH CHECK (auth.role() = 'authenticated');

-- Suspensions: public read (to show warning banner)
CREATE POLICY "Suspensions are public"
    ON seller_suspensions FOR SELECT USING (true);

-- Reviews: active reviews are public; owner can update reply
CREATE POLICY "Active reviews are public"
    ON reviews FOR SELECT USING (status = 'active');
CREATE POLICY "Auth users can post reviews"
    ON reviews FOR INSERT WITH CHECK (auth.uid() = reviewer_id);
CREATE POLICY "Reviewers can update own review"
    ON reviews FOR UPDATE USING (auth.uid() = reviewer_id);
CREATE POLICY "Sellers can add reply"
    ON reviews FOR UPDATE USING (auth.uid() = seller_id);

-- Review photos: public read; linked to review owner for insert/delete
CREATE POLICY "Review photos are public"
    ON review_photos FOR SELECT USING (true);
CREATE POLICY "Review owners can add photos"
    ON review_photos FOR INSERT WITH CHECK (
        EXISTS (SELECT 1 FROM reviews WHERE reviews.id = review_id AND reviews.reviewer_id = auth.uid())
    );
CREATE POLICY "Review owners can delete photos"
    ON review_photos FOR DELETE USING (
        EXISTS (SELECT 1 FROM reviews WHERE reviews.id = review_id AND reviews.reviewer_id = auth.uid())
    );

-- Review helpful votes: auth users
CREATE POLICY "Auth users can vote helpful"
    ON review_helpful_votes FOR ALL USING (auth.uid() = voter_id);

-- Product views: anyone can insert; no sensitive data
CREATE POLICY "Anyone can log product views"
    ON product_views FOR INSERT WITH CHECK (true);
CREATE POLICY "Sellers can see own product views"
    ON product_views FOR SELECT USING (
        EXISTS (SELECT 1 FROM products WHERE products.id = product_id AND products.seller_id = auth.uid())
    );

-- Seller performance: public read
CREATE POLICY "Seller performance is public"
    ON seller_performance FOR SELECT USING (true);

-- User settings: owner only
CREATE POLICY "Users manage own settings"
    ON user_settings FOR ALL USING (auth.uid() = user_id);
