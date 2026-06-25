-- ============================================================================
-- SELLORA — MODERATION ENGINE SCHEMA
-- Run AFTER schema.sql, schema_seller_profile.sql, schema_seller_profile_v2.sql
-- ============================================================================

-- ============================================================================
-- 1. MODERATION RULES
-- Stores all detection patterns and rules
-- ============================================================================

CREATE TABLE IF NOT EXISTS moderation_rules (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    rule_key        text NOT NULL UNIQUE,
    category        text NOT NULL CHECK (category IN (
                        'off_platform','email','phone','scam','harassment',
                        'spam','automation','hate_speech','phishing',
                        'illegal_content','prohibited_item','fraud'
                    )),
    subcategory     text,
    pattern         text NOT NULL,           -- regex pattern
    pattern_type    text DEFAULT 'regex' CHECK (pattern_type IN ('regex','keyword','fuzzy','ml')),
    severity        integer DEFAULT 50 CHECK (severity BETWEEN 0 AND 100),
    action          text DEFAULT 'flag' CHECK (action IN ('allow','flag','warn','remove','suspend','escalate')),
    description     text,
    examples        text[],
    is_active       boolean DEFAULT true,
    applies_to      text[] DEFAULT ARRAY['message','listing','profile','review'],
    weight          numeric(5,2) DEFAULT 1.0,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 2. MODERATION LOGS
-- Full audit log of every moderation decision
-- ============================================================================

CREATE TABLE IF NOT EXISTS moderation_logs (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    content_type    text NOT NULL CHECK (content_type IN ('message','listing','profile','review','comment')),
    content_id      uuid NOT NULL,
    user_id         uuid REFERENCES profiles(id) ON DELETE SET NULL,
    raw_content     text,
    cleaned_content text,
    -- Scores
    spam_score      integer DEFAULT 0 CHECK (spam_score BETWEEN 0 AND 100),
    fraud_score     integer DEFAULT 0 CHECK (fraud_score BETWEEN 0 AND 100),
    abuse_score     integer DEFAULT 0 CHECK (abuse_score BETWEEN 0 AND 100),
    overall_score   integer DEFAULT 0 CHECK (overall_score BETWEEN 0 AND 100),
    -- Decision
    decision        text NOT NULL CHECK (decision IN ('allowed','sanitized','hidden','removed','escalated','pending')),
    violations      jsonb DEFAULT '[]'::jsonb,      -- [{rule_key, matched_text, severity}]
    rules_matched   text[] DEFAULT '{}',
    -- Metadata
    processing_ms   integer,
    model_version   text DEFAULT '1.0',
    reviewed_by     uuid REFERENCES profiles(id) ON DELETE SET NULL,
    reviewed_at     timestamp with time zone,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 3. MODERATION ACTIONS
-- Actions taken against content or users
-- ============================================================================

CREATE TABLE IF NOT EXISTS moderation_actions (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    log_id          uuid REFERENCES moderation_logs(id) ON DELETE CASCADE,
    user_id         uuid REFERENCES profiles(id) ON DELETE CASCADE,
    action_type     text NOT NULL CHECK (action_type IN (
                        'allow','warn','remove_message','hide_listing',
                        'suspend_messaging','suspend_account','escalate_review',
                        'cooldown','shadow_ban','flag_for_review'
                    )),
    reason          text,
    violation_category text,
    duration_hours  integer,                -- for suspensions
    expires_at      timestamp with time zone,
    is_active       boolean DEFAULT true,
    auto_action     boolean DEFAULT true,   -- true = automated, false = manual
    applied_by      uuid REFERENCES profiles(id) ON DELETE SET NULL,
    revoked_at      timestamp with time zone,
    revoked_by      uuid REFERENCES profiles(id) ON DELETE SET NULL,
    notes           text,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 4. VIOLATION HISTORY
-- Per-user violation tracking
-- ============================================================================

CREATE TABLE IF NOT EXISTS violation_history (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                 uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    violation_category      text NOT NULL,
    severity                integer NOT NULL CHECK (severity BETWEEN 0 AND 100),
    content_type            text NOT NULL,
    content_id              uuid,
    log_id                  uuid REFERENCES moderation_logs(id) ON DELETE SET NULL,
    action_taken            text,
    is_severe               boolean DEFAULT false,  -- severity >= 61
    created_at              timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 5. USER RISK SCORES
-- Real-time risk profile per user
-- ============================================================================

CREATE TABLE IF NOT EXISTS user_risk_scores (
    user_id             uuid PRIMARY KEY REFERENCES profiles(id) ON DELETE CASCADE,
    spam_score          integer DEFAULT 0 CHECK (spam_score BETWEEN 0 AND 100),
    fraud_score         integer DEFAULT 0 CHECK (fraud_score BETWEEN 0 AND 100),
    abuse_score         integer DEFAULT 0 CHECK (abuse_score BETWEEN 0 AND 100),
    trust_score         integer DEFAULT 100 CHECK (trust_score BETWEEN 0 AND 100),
    seller_risk_score   integer DEFAULT 0 CHECK (seller_risk_score BETWEEN 0 AND 100),
    -- Violation counts
    total_violations        integer DEFAULT 0,
    severe_violations       integer DEFAULT 0,
    off_platform_attempts   integer DEFAULT 0,
    spam_count              integer DEFAULT 0,
    harassment_count        integer DEFAULT 0,
    scam_count              integer DEFAULT 0,
    -- Risk level
    risk_level          text DEFAULT 'low' CHECK (risk_level IN ('low','medium','high','critical')),
    is_suspended        boolean DEFAULT false,
    is_shadow_banned    boolean DEFAULT false,
    last_violation_at   timestamp with time zone,
    last_calculated_at  timestamp with time zone DEFAULT timezone('utc', now()),
    updated_at          timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 6. BLOCKED MESSAGES
-- Messages that were blocked or removed
-- ============================================================================

CREATE TABLE IF NOT EXISTS blocked_messages (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    original_message_id uuid,               -- references messages(id) if exists
    chat_id         uuid,
    sender_id       uuid REFERENCES profiles(id) ON DELETE CASCADE,
    receiver_id     uuid REFERENCES profiles(id) ON DELETE SET NULL,
    raw_content     text NOT NULL,
    block_reason    text NOT NULL,
    violation_category text,
    overall_score   integer DEFAULT 0,
    violations      jsonb DEFAULT '[]'::jsonb,
    log_id          uuid REFERENCES moderation_logs(id) ON DELETE SET NULL,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 7. APPEALS
-- User appeals of moderation decisions
-- ============================================================================

CREATE TABLE IF NOT EXISTS appeals (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    log_id          uuid REFERENCES moderation_logs(id) ON DELETE SET NULL,
    action_id       uuid REFERENCES moderation_actions(id) ON DELETE SET NULL,
    content_type    text,
    content_id      uuid,
    reason          text NOT NULL,
    additional_info text,
    status          text DEFAULT 'pending' CHECK (status IN ('pending','under_review','approved','denied','auto_denied')),
    reviewed_by     uuid REFERENCES profiles(id) ON DELETE SET NULL,
    reviewed_at     timestamp with time zone,
    resolution_note text,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    updated_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 8. USER SUSPENSIONS
-- Messaging suspensions with escalating durations
-- ============================================================================

CREATE TABLE IF NOT EXISTS user_suspensions (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    suspension_type text DEFAULT 'messaging' CHECK (suspension_type IN ('messaging','selling','account')),
    reason          text NOT NULL,
    violation_category text,
    duration_hours  integer NOT NULL,
    started_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    expires_at      timestamp with time zone NOT NULL,
    is_permanent    boolean DEFAULT false,
    is_active       boolean DEFAULT true,
    offense_number  integer DEFAULT 1,      -- 1st, 2nd, 3rd, etc.
    action_id       uuid REFERENCES moderation_actions(id) ON DELETE SET NULL,
    lifted_at       timestamp with time zone,
    lifted_by       uuid REFERENCES profiles(id) ON DELETE SET NULL,
    lift_reason     text,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- 9. MESSAGE MODERATION QUEUE
-- Async moderation queue for messages
-- ============================================================================

CREATE TABLE IF NOT EXISTS message_moderation_queue (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id      uuid NOT NULL,
    chat_id         uuid NOT NULL,
    sender_id       uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    content         text NOT NULL,
    status          text DEFAULT 'pending' CHECK (status IN (
                        'pending','processing','approved','removed','flagged','under_review'
                    )),
    priority        integer DEFAULT 5 CHECK (priority BETWEEN 1 AND 10),
    attempts        integer DEFAULT 0,
    last_attempt_at timestamp with time zone,
    result          jsonb,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL,
    processed_at    timestamp with time zone
);

-- ============================================================================
-- 10. MODERATION REPORTS (user-generated)
-- ============================================================================

CREATE TABLE IF NOT EXISTS moderation_reports (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id     uuid REFERENCES profiles(id) ON DELETE SET NULL,
    reported_user_id uuid REFERENCES profiles(id) ON DELETE CASCADE,
    content_type    text CHECK (content_type IN ('message','listing','profile','review','shop')),
    content_id      uuid,
    reason          text NOT NULL CHECK (reason IN (
                        'spam','scam','harassment','hate_speech','fake_listing',
                        'off_platform','counterfeit','inappropriate','phishing','other'
                    )),
    description     text,
    evidence        jsonb DEFAULT '[]'::jsonb,
    status          text DEFAULT 'pending' CHECK (status IN ('pending','reviewed','actioned','dismissed')),
    reviewed_by     uuid REFERENCES profiles(id) ON DELETE SET NULL,
    reviewed_at     timestamp with time zone,
    action_taken    text,
    created_at      timestamp with time zone DEFAULT timezone('utc', now()) NOT NULL
);

-- ============================================================================
-- EXTEND MESSAGES TABLE
-- ============================================================================

ALTER TABLE messages
    ADD COLUMN IF NOT EXISTS moderation_status text DEFAULT 'approved'
        CHECK (moderation_status IN ('pending','approved','removed','flagged','under_review')),
    ADD COLUMN IF NOT EXISTS moderation_score   integer DEFAULT 0,
    ADD COLUMN IF NOT EXISTS moderation_log_id  uuid,
    ADD COLUMN IF NOT EXISTS removed_at         timestamp with time zone,
    ADD COLUMN IF NOT EXISTS removal_reason     text;

-- ============================================================================
-- INDEXES
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_moderation_logs_content       ON moderation_logs(content_type, content_id);
CREATE INDEX IF NOT EXISTS idx_moderation_logs_user          ON moderation_logs(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_moderation_logs_decision      ON moderation_logs(decision, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_moderation_actions_user       ON moderation_actions(user_id, is_active);
CREATE INDEX IF NOT EXISTS idx_violation_history_user        ON violation_history(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_violation_history_category    ON violation_history(violation_category);
CREATE INDEX IF NOT EXISTS idx_user_risk_scores_level        ON user_risk_scores(risk_level);
CREATE INDEX IF NOT EXISTS idx_user_risk_scores_trust        ON user_risk_scores(trust_score ASC);
CREATE INDEX IF NOT EXISTS idx_blocked_messages_sender       ON blocked_messages(sender_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_blocked_messages_chat         ON blocked_messages(chat_id);
CREATE INDEX IF NOT EXISTS idx_appeals_user                  ON appeals(user_id, status);
CREATE INDEX IF NOT EXISTS idx_user_suspensions_user         ON user_suspensions(user_id, is_active);
CREATE INDEX IF NOT EXISTS idx_user_suspensions_expires      ON user_suspensions(expires_at) WHERE is_active = true;
CREATE INDEX IF NOT EXISTS idx_message_mod_queue_status      ON message_moderation_queue(status, priority DESC, created_at ASC);
CREATE INDEX IF NOT EXISTS idx_message_mod_queue_message     ON message_moderation_queue(message_id);
CREATE INDEX IF NOT EXISTS idx_moderation_reports_reporter   ON moderation_reports(reporter_id);
CREATE INDEX IF NOT EXISTS idx_moderation_reports_reported   ON moderation_reports(reported_user_id, status);
CREATE INDEX IF NOT EXISTS idx_moderation_rules_category     ON moderation_rules(category, is_active);
CREATE INDEX IF NOT EXISTS idx_messages_moderation_status    ON messages(moderation_status) WHERE moderation_status != 'approved';

-- ============================================================================
-- TRIGGER — Auto-create user_risk_scores on new profile
-- ============================================================================

CREATE OR REPLACE FUNCTION public.init_user_risk_scores()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO user_risk_scores (user_id) VALUES (NEW.id)
    ON CONFLICT (user_id) DO NOTHING;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_init_user_risk_scores
    AFTER INSERT ON profiles
    FOR EACH ROW EXECUTE FUNCTION public.init_user_risk_scores();

-- ============================================================================
-- TRIGGER — Expire suspensions automatically
-- ============================================================================

CREATE OR REPLACE FUNCTION public.expire_suspensions()
RETURNS TRIGGER AS $$
BEGIN
    UPDATE user_suspensions
    SET is_active = false
    WHERE is_active = true
      AND is_permanent = false
      AND expires_at <= timezone('utc', now());

    UPDATE user_risk_scores
    SET is_suspended = EXISTS (
        SELECT 1 FROM user_suspensions
        WHERE user_id = user_risk_scores.user_id
          AND is_active = true
          AND suspension_type = 'messaging'
    );

    RETURN NULL;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

-- ============================================================================
-- TRIGGER — Update risk level on user_risk_scores change
-- ============================================================================

CREATE OR REPLACE FUNCTION public.update_risk_level()
RETURNS TRIGGER AS $$
DECLARE
    v_level text;
BEGIN
    v_level := CASE
        WHEN NEW.fraud_score >= 81 OR NEW.abuse_score >= 81 OR NEW.spam_score >= 81 THEN 'critical'
        WHEN NEW.fraud_score >= 61 OR NEW.abuse_score >= 61 OR NEW.spam_score >= 61 THEN 'high'
        WHEN NEW.fraud_score >= 31 OR NEW.abuse_score >= 31 OR NEW.spam_score >= 31 THEN 'medium'
        ELSE 'low'
    END;

    NEW.risk_level := v_level;
    NEW.trust_score := GREATEST(0, LEAST(100,
        100
        - (NEW.spam_score * 0.2)::integer
        - (NEW.fraud_score * 0.4)::integer
        - (NEW.abuse_score * 0.3)::integer
        - (NEW.severe_violations * 5)
    ));
    NEW.updated_at := timezone('utc', now());

    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_update_risk_level
    BEFORE UPDATE ON user_risk_scores
    FOR EACH ROW EXECUTE FUNCTION public.update_risk_level();

-- ============================================================================
-- TRIGGER — Increment violation counters on new violation_history
-- ============================================================================

CREATE OR REPLACE FUNCTION public.increment_violation_counts()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO user_risk_scores (user_id, total_violations, severe_violations)
    VALUES (NEW.user_id, 1, CASE WHEN NEW.is_severe THEN 1 ELSE 0 END)
    ON CONFLICT (user_id) DO UPDATE SET
        total_violations  = user_risk_scores.total_violations + 1,
        severe_violations = user_risk_scores.severe_violations + (CASE WHEN NEW.is_severe THEN 1 ELSE 0 END),
        last_violation_at = timezone('utc', now()),
        spam_score = CASE WHEN NEW.violation_category = 'spam'
            THEN LEAST(100, user_risk_scores.spam_score + NEW.severity / 5) ELSE user_risk_scores.spam_score END,
        fraud_score = CASE WHEN NEW.violation_category IN ('scam','fraud','phishing')
            THEN LEAST(100, user_risk_scores.fraud_score + NEW.severity / 4) ELSE user_risk_scores.fraud_score END,
        abuse_score = CASE WHEN NEW.violation_category IN ('harassment','hate_speech','off_platform')
            THEN LEAST(100, user_risk_scores.abuse_score + NEW.severity / 4) ELSE user_risk_scores.abuse_score END,
        off_platform_attempts = CASE WHEN NEW.violation_category = 'off_platform'
            THEN user_risk_scores.off_platform_attempts + 1 ELSE user_risk_scores.off_platform_attempts END,
        spam_count = CASE WHEN NEW.violation_category = 'spam'
            THEN user_risk_scores.spam_count + 1 ELSE user_risk_scores.spam_count END,
        harassment_count = CASE WHEN NEW.violation_category IN ('harassment','hate_speech')
            THEN user_risk_scores.harassment_count + 1 ELSE user_risk_scores.harassment_count END,
        scam_count = CASE WHEN NEW.violation_category IN ('scam','fraud','phishing')
            THEN user_risk_scores.scam_count + 1 ELSE user_risk_scores.scam_count END;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER;

CREATE OR REPLACE TRIGGER trg_increment_violation_counts
    AFTER INSERT ON violation_history
    FOR EACH ROW EXECUTE FUNCTION public.increment_violation_counts();

-- ============================================================================
-- SEED MODERATION RULES
-- ============================================================================

INSERT INTO moderation_rules (rule_key, category, pattern, pattern_type, severity, action, description, applies_to) VALUES

-- OFF-PLATFORM: WhatsApp
('off_platform_whatsapp_1', 'off_platform', '(?i)w[\s._\-@+*|]*h[\s._\-@+*|]*a[\s._\-@+*|]*t[\s._\-@+*|]*s[\s._\-@+*|]*a[\s._\-@+*|]*p[\s._\-@+*|]*p', 'regex', 70, 'remove_message', 'WhatsApp obfuscated detection', ARRAY['message','listing']),
('off_platform_whatsapp_2', 'off_platform', '(?i)(wh[@4a]ts[a@4]pp|wh4ts4pp|whts\s*app|w\.h\.a\.t\.s\.a\.p\.p)', 'regex', 70, 'remove_message', 'WhatsApp variant detection', ARRAY['message','listing']),
('off_platform_whatsapp_3', 'off_platform', '(?i)(wa[:\s]+\+?[\d]|whatsapp\s*[:\s]+\+?[\d])', 'regex', 75, 'remove_message', 'WhatsApp with number', ARRAY['message','listing']),

-- OFF-PLATFORM: Telegram
('off_platform_telegram_1', 'off_platform', '(?i)t[\s._\-@+*|]*e[\s._\-@+*|]*l[\s._\-@+*|]*e[\s._\-@+*|]*g[\s._\-@+*|]*r[\s._\-@+*|]*a[\s._\-@+*|]*m', 'regex', 70, 'remove_message', 'Telegram obfuscated detection', ARRAY['message','listing']),
('off_platform_telegram_2', 'off_platform', '(?i)(t3legram|tele\s*gram|t\.e\.l\.e\.g\.r\.a\.m|tg\s*[:\s]+@?\w+)', 'regex', 70, 'remove_message', 'Telegram variant detection', ARRAY['message','listing']),
('off_platform_telegram_3', 'off_platform', '(?i)(telegram\s*[:\s]+@?\w+|t\.me\/\w+|tg\.me\/\w+)', 'regex', 75, 'remove_message', 'Telegram link/username', ARRAY['message','listing']),

-- OFF-PLATFORM: Instagram
('off_platform_instagram_1', 'off_platform', '(?i)i[\s._\-@+*|]*n[\s._\-@+*|]*s[\s._\-@+*|]*t[\s._\-@+*|]*a[\s._\-@+*|]*g[\s._\-@+*|]*r[\s._\-@+*|]*a[\s._\-@+*|]*m', 'regex', 65, 'remove_message', 'Instagram obfuscated', ARRAY['message','listing']),
('off_platform_instagram_2', 'off_platform', '(?i)(1nstagram|insta\s*gram|ig\s*[:\s]+@?\w+|instagram\s*[:\s]+@?\w+)', 'regex', 65, 'remove_message', 'Instagram variant', ARRAY['message','listing']),

-- OFF-PLATFORM: Facebook
('off_platform_facebook_1', 'off_platform', '(?i)f[\s._\-@+*|]*a[\s._\-@+*|]*c[\s._\-@+*|]*e[\s._\-@+*|]*b[\s._\-@+*|]*o[\s._\-@+*|]*o[\s._\-@+*|]*k', 'regex', 65, 'remove_message', 'Facebook obfuscated', ARRAY['message','listing']),
('off_platform_facebook_2', 'off_platform', '(?i)(f4cebook|face\s*book|fb\s*[:\s]+\w+|facebook\.com\/\w+)', 'regex', 65, 'remove_message', 'Facebook variant', ARRAY['message','listing']),

-- OFF-PLATFORM: Discord
('off_platform_discord_1', 'off_platform', '(?i)d[\s._\-@+*|]*i[\s._\-@+*|]*s[\s._\-@+*|]*c[\s._\-@+*|]*o[\s._\-@+*|]*r[\s._\-@+*|]*d', 'regex', 65, 'remove_message', 'Discord obfuscated', ARRAY['message','listing']),
('off_platform_discord_2', 'off_platform', '(?i)(d1scord|discrd|discord\s*[:\s]+\w+#\d+|discord\.gg\/\w+)', 'regex', 70, 'remove_message', 'Discord variant', ARRAY['message','listing']),

-- OFF-PLATFORM: Skype / Signal / Line / WeChat / Snapchat
('off_platform_skype',    'off_platform', '(?i)(skype|sk[y1]pe)[\s:]+\w+', 'regex', 65, 'remove_message', 'Skype sharing', ARRAY['message','listing']),
('off_platform_signal',   'off_platform', '(?i)(signal\s*app|signal\s*[:\s]+\+?[\d])', 'regex', 65, 'remove_message', 'Signal sharing', ARRAY['message','listing']),
('off_platform_snapchat', 'off_platform', '(?i)(snapchat|snap\s*chat|sc\s*[:\s]+\w+)', 'regex', 65, 'remove_message', 'Snapchat sharing', ARRAY['message','listing']),
('off_platform_wechat',   'off_platform', '(?i)(wechat|we\s*chat|weixin)', 'regex', 65, 'remove_message', 'WeChat sharing', ARRAY['message','listing']),
('off_platform_line',     'off_platform', '(?i)(line\s*id\s*[:\s]+\w+|line\s*app)', 'regex', 60, 'remove_message', 'Line sharing', ARRAY['message','listing']),

-- EMAIL DETECTION
('email_standard',       'email', '[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}', 'regex', 65, 'remove_message', 'Standard email address', ARRAY['message','listing']),
('email_gmail',          'email', '(?i)(g[\s._\-]*m[\s._\-]*a[\s._\-]*i[\s._\-]*l)', 'regex', 60, 'remove_message', 'Gmail obfuscated', ARRAY['message','listing']),
('email_yahoo',          'email', '(?i)(y[\s._\-]*a[\s._\-]*h[\s._\-]*o[\s._\-]*o)', 'regex', 60, 'remove_message', 'Yahoo obfuscated', ARRAY['message','listing']),
('email_outlook',        'email', '(?i)(outlook|hotmail|protonmail|icloud)', 'regex', 60, 'remove_message', 'Email provider mention', ARRAY['message','listing']),
('email_written_out',    'email', '(?i)(\w+\s*[\(\[]?at[\)\]]?\s*\w+\s*[\(\[]?dot[\)\]]?\s*\w+)', 'regex', 70, 'remove_message', 'Email written out (john at gmail dot com)', ARRAY['message','listing']),
('email_symbol_at',      'email', '(?i)\w+\s*[\(\[{<]?\s*[@＠]\s*[\)\]}>]?\s*\w+\s*[.·]\s*\w{2,}', 'regex', 65, 'remove_message', 'Email with symbol @ substitution', ARRAY['message','listing']),

-- PHONE DETECTION
('phone_international',  'phone', '(\+?[1-9]\d{0,2}[\s.\-]?)?(\(?\d{2,4}\)?[\s.\-]?){2,}\d{3,4}', 'regex', 65, 'remove_message', 'International phone number', ARRAY['message','listing']),
('phone_spaced',         'phone', '(?i)(\d[\s.\-]*){7,15}', 'regex', 55, 'flag', 'Spaced phone number', ARRAY['message','listing']),
('phone_written',        'phone', '(?i)(my\s*number|call\s*me|text\s*me|ring\s*me|phone\s*[:\s]+\d)', 'regex', 60, 'remove_message', 'Phone sharing intent', ARRAY['message','listing']),
('phone_whatsapp_number', 'phone', '(?i)(wa|whatsapp)[\s:]*\+?[\d][\d\s.\-]{6,}', 'regex', 75, 'remove_message', 'WhatsApp number sharing', ARRAY['message','listing']),

-- SCAM DETECTION
('scam_pay_outside',     'scam', '(?i)(pay\s*(outside|off|away\s*from)\s*(app|platform|sellora))', 'regex', 80, 'remove_message', 'Pay outside app', ARRAY['message','listing']),
('scam_advance_payment', 'scam', '(?i)(advance\s*pay|send\s*deposit|upfront\s*pay|pay\s*first)', 'regex', 75, 'remove_message', 'Advance payment request', ARRAY['message','listing']),
('scam_western_union',   'scam', '(?i)(western\s*union|moneygram|money\s*order)', 'regex', 85, 'remove_message', 'Western Union / money transfer', ARRAY['message','listing']),
('scam_crypto',          'scam', '(?i)(pay\s*(with\s*)?(bitcoin|crypto|btc|eth|usdt|binance)|send\s*(btc|crypto|bitcoin))', 'regex', 80, 'remove_message', 'Crypto payment scam', ARRAY['message','listing']),
('scam_bank_transfer',   'scam', '(?i)(bank\s*transfer\s*only|direct\s*deposit|wire\s*transfer)', 'regex', 70, 'remove_message', 'Bank transfer only', ARRAY['message','listing']),
('scam_gift_card',       'scam', '(?i)(gift\s*card|itunes\s*card|amazon\s*card|google\s*play\s*card|steam\s*card)', 'regex', 85, 'remove_message', 'Gift card payment', ARRAY['message','listing']),
('scam_verify_account',  'scam', '(?i)(verify\s*your\s*account|confirm\s*your\s*(details|info|account)|account\s*verification)', 'regex', 75, 'remove_message', 'Account verification scam', ARRAY['message','listing']),
('scam_click_link',      'scam', '(?i)(click\s*(this|here|the)\s*(link|url)|follow\s*(this\s*)?link)', 'regex', 70, 'flag', 'Click link phishing', ARRAY['message','listing']),
('scam_investment',      'scam', '(?i)(investment\s*opportunit|guaranteed\s*profit|daily\s*returns|passive\s*income)', 'regex', 80, 'remove_message', 'Investment scam', ARRAY['message','listing']),
('scam_too_good',        'scam', '(?i)(100%\s*safe|guaranteed|no\s*risk|risk\s*free|double\s*your\s*money)', 'regex', 65, 'flag', 'Too good to be true', ARRAY['message','listing']),

-- URL / EXTERNAL LINKS
('url_external',         'off_platform', '(?i)(https?:\/\/(?!sellora\.app)[^\s]+|www\.[^\s]+)', 'regex', 70, 'remove_message', 'External URL sharing', ARRAY['message','listing']),
('url_shortener',        'off_platform', '(?i)(bit\.ly|tinyurl|t\.co|goo\.gl|ow\.ly|tiny\.cc|is\.gd|buff\.ly|rb\.gy)', 'regex', 75, 'remove_message', 'URL shortener', ARRAY['message','listing']),

-- HARASSMENT
('harassment_threat',    'harassment', '(?i)(i\s*will\s*(kill|hurt|find|destroy)|you\s*will\s*(regret|pay\s*for)|watch\s*your\s*back)', 'regex', 90, 'remove_message', 'Physical threat', ARRAY['message','review']),
('harassment_bully',     'harassment', '(?i)(you\s*are\s*(stupid|idiot|moron|trash|worthless|garbage)|loser|pathetic\s*(seller|person))', 'regex', 70, 'remove_message', 'Bullying language', ARRAY['message','review']),
('harassment_hate',      'harassment', '(?i)(hate\s*speech_placeholder)', 'regex', 90, 'remove_message', 'Hate speech', ARRAY['message','review','listing']),

-- SPAM
('spam_repeated_contact', 'spam', '(?i)(contact\s*me|reach\s*me|message\s*me|dm\s*me|hit\s*me\s*up)\s*(at|on|via|through)\s*\w+', 'regex', 65, 'remove_message', 'Repeated contact solicitation', ARRAY['message','listing']),
('spam_excessive_caps',   'spam', '[A-Z]{10,}', 'regex', 30, 'flag', 'Excessive capitalization', ARRAY['message','listing']),
('spam_repeated_chars',   'spam', '(.)\1{5,}', 'regex', 25, 'flag', 'Repeated characters', ARRAY['message','listing']),

ON CONFLICT (rule_key) DO NOTHING;

-- ============================================================================
-- ROW LEVEL SECURITY
-- ============================================================================

ALTER TABLE moderation_rules             ENABLE ROW LEVEL SECURITY;
ALTER TABLE moderation_logs              ENABLE ROW LEVEL SECURITY;
ALTER TABLE moderation_actions           ENABLE ROW LEVEL SECURITY;
ALTER TABLE violation_history            ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_risk_scores             ENABLE ROW LEVEL SECURITY;
ALTER TABLE blocked_messages             ENABLE ROW LEVEL SECURITY;
ALTER TABLE appeals                      ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_suspensions             ENABLE ROW LEVEL SECURITY;
ALTER TABLE message_moderation_queue     ENABLE ROW LEVEL SECURITY;
ALTER TABLE moderation_reports           ENABLE ROW LEVEL SECURITY;

-- Moderation rules: public read (app needs to know rules)
CREATE POLICY "Moderation rules public read"     ON moderation_rules FOR SELECT USING (is_active = true);

-- Moderation logs: service role only (admin)
CREATE POLICY "Moderation logs service role"     ON moderation_logs FOR ALL USING (auth.role() = 'service_role');

-- Actions: users can read their own
CREATE POLICY "Users read own actions"           ON moderation_actions FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY "Service role manages actions"     ON moderation_actions FOR ALL USING (auth.role() = 'service_role');

-- Violation history: users read own
CREATE POLICY "Users read own violations"        ON violation_history FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY "Service role manages violations"  ON violation_history FOR ALL USING (auth.role() = 'service_role');

-- Risk scores: public read (for trust display); full write via service role
CREATE POLICY "Risk scores public read"          ON user_risk_scores FOR SELECT USING (true);
CREATE POLICY "Risk scores service role write"   ON user_risk_scores FOR ALL USING (auth.role() = 'service_role');

-- Blocked messages: sender/receiver read own
CREATE POLICY "Blocked messages user read"       ON blocked_messages FOR SELECT
    USING (auth.uid() = sender_id OR auth.uid() = receiver_id);
CREATE POLICY "Blocked messages service write"   ON blocked_messages FOR ALL USING (auth.role() = 'service_role');

-- Appeals: user manages own
CREATE POLICY "Users manage own appeals"         ON appeals FOR ALL USING (auth.uid() = user_id);
CREATE POLICY "Service role manages appeals"     ON appeals FOR ALL USING (auth.role() = 'service_role');

-- Suspensions: user reads own
CREATE POLICY "Users read own suspensions"       ON user_suspensions FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY "Service role manages suspensions" ON user_suspensions FOR ALL USING (auth.role() = 'service_role');

-- Queue: service role only
CREATE POLICY "Queue service role"               ON message_moderation_queue FOR ALL USING (auth.role() = 'service_role');

-- Reports: auth users insert; read own
CREATE POLICY "Auth users submit reports"        ON moderation_reports FOR INSERT WITH CHECK (auth.role() = 'authenticated');
CREATE POLICY "Users read own reports"           ON moderation_reports FOR SELECT USING (auth.uid() = reporter_id);
CREATE POLICY "Service role manages reports"     ON moderation_reports FOR ALL USING (auth.role() = 'service_role');
