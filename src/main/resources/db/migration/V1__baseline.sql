-- VietLineage Flyway baseline V1
-- Generated from JPA entities at 2026-09-16 (36 tables + 2 join tables).
-- Postgres dialect. Hibernate ddl-auto=validate must pass against this schema.
-- Note: subscription_orders uses plural name (fixed from singular subscription_order).

-- ============ CORE ============

CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255),
    phone VARCHAR(255),
    avatar_url VARCHAR(255),
    status VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE clans (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(255) NOT NULL UNIQUE,
    description VARCHAR(255),
    avatar_url VARCHAR(255),
    cover_url VARCHAR(255),
    owner_id BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE clan_roles (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(255) NOT NULL,
    description VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_clan_roles_clan_code UNIQUE (clan_id, code)
);

CREATE TABLE clan_memberships (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    clan_id BIGINT NOT NULL,
    role_id BIGINT,
    status VARCHAR(255),
    joined_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_clan_memberships_user_clan UNIQUE (user_id, clan_id)
);

CREATE TABLE clan_committee_terms (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    term_name VARCHAR(255) NOT NULL,
    term_start_date DATE,
    term_end_date DATE,
    description VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE clan_committee_memberships (
    id BIGSERIAL PRIMARY KEY,
    term_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    position VARCHAR(255),
    start_date DATE,
    end_date DATE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_clan_committee_memberships_term_member UNIQUE (term_id, member_id)
);

CREATE TABLE family_trees (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    avatar_url VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE family_members (
    id BIGSERIAL PRIMARY KEY,
    family_tree_id BIGINT NOT NULL,
    user_id BIGINT,
    full_name VARCHAR(255) NOT NULL,
    gender VARCHAR(255),
    date_of_birth DATE,
    date_of_death DATE,
    biography TEXT,
    hometown VARCHAR(255),
    avatar_url VARCHAR(255),
    generation_level INTEGER,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE family_relationships (
    id BIGSERIAL PRIMARY KEY,
    from_member_id BIGINT NOT NULL,
    to_member_id BIGINT NOT NULL,
    relationship_type VARCHAR(255) NOT NULL,
    description VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE invitations (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    inviter_id BIGINT NOT NULL,
    invitee_email VARCHAR(255) NOT NULL,
    invitee_id BIGINT,
    invite_code VARCHAR(255) NOT NULL UNIQUE,
    status VARCHAR(255),
    expired_at TIMESTAMP,
    trusted_issuance BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE locations (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    location_type VARCHAR(32) NOT NULL DEFAULT 'OTHER',
    visibility VARCHAR(16) NOT NULL DEFAULT 'MEMBERS_ONLY',
    address VARCHAR(255),
    commune VARCHAR(255),
    district VARCHAR(255),
    province VARCHAR(255),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    description VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_locations_clan_type ON locations (clan_id, location_type);
CREATE INDEX idx_clans_owner ON clans (owner_id);

CREATE TABLE events (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    organizer_id BIGINT,
    related_member_id BIGINT,
    location_id BIGINT,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    start_time TIMESTAMP,
    end_time TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- ============ WEBSITE / MEDIA / TUONG TAC ============

CREATE TABLE clan_websites (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL UNIQUE,
    slug VARCHAR(255) UNIQUE,
    title VARCHAR(255),
    description TEXT,
    theme VARCHAR(255),
    is_published BOOLEAN,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE posts (
    id BIGSERIAL PRIMARY KEY,
    website_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    slug VARCHAR(255),
    content TEXT,
    excerpt VARCHAR(255),
    cover_image_url VARCHAR(255),
    status VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE post_properties (
    id BIGSERIAL PRIMARY KEY,
    post_id BIGINT NOT NULL,
    property_key VARCHAR(255) NOT NULL,
    property_value TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE media_albums (
    id BIGSERIAL PRIMARY KEY,
    clan_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    description VARCHAR(255),
    cover_url VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE media_assets (
    id BIGSERIAL PRIMARY KEY,
    album_id BIGINT,
    uploader_id BIGINT,
    file_url VARCHAR(255),
    thumbnail_url VARCHAR(255),
    media_type VARCHAR(255),
    file_size BIGINT,
    mime_type VARCHAR(255),
    caption VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE family_member_media (
    family_member_id BIGINT NOT NULL,
    media_asset_id BIGINT NOT NULL,
    PRIMARY KEY (family_member_id, media_asset_id)
);

CREATE TABLE event_media (
    event_id BIGINT NOT NULL,
    media_asset_id BIGINT NOT NULL,
    PRIMARY KEY (event_id, media_asset_id)
);

CREATE TABLE access_codes (
    id BIGSERIAL PRIMARY KEY,
    website_id BIGINT NOT NULL,
    code VARCHAR(255) NOT NULL UNIQUE,
    note VARCHAR(255),
    max_uses INTEGER,
    used_count INTEGER,
    expires_at TIMESTAMP,
    is_active BOOLEAN,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE access_logs (
    id BIGSERIAL PRIMARY KEY,
    access_code_id BIGINT NOT NULL,
    user_id BIGINT,
    ip_address VARCHAR(255),
    user_agent VARCHAR(255),
    accessed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE restoration_requests (
    id BIGSERIAL PRIMARY KEY,
    original_media_id BIGINT NOT NULL,
    restored_media_id BIGINT UNIQUE,
    requester_id BIGINT,
    status VARCHAR(255),
    note TEXT,
    result_note TEXT,
    requested_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- ============ KIEM DUYET ============

CREATE TABLE change_proposals (
    id BIGSERIAL PRIMARY KEY,
    proposer_id BIGINT NOT NULL,
    family_tree_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    payload_json TEXT,
    status VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE change_reviews (
    id BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    decision VARCHAR(255),
    comment TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE duplicate_suggestions (
    id BIGSERIAL PRIMARY KEY,
    source_member_id BIGINT NOT NULL,
    duplicate_member_id BIGINT NOT NULL,
    confidence_score DOUBLE PRECISION,
    status VARCHAR(255),
    reviewer_id BIGINT,
    note VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE source_evidences (
    id BIGSERIAL PRIMARY KEY,
    family_member_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    source_type VARCHAR(255),
    source_url VARCHAR(255),
    file_url VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE reports (
    id BIGSERIAL PRIMARY KEY,
    reporter_id BIGINT NOT NULL,
    target_type VARCHAR(255) NOT NULL,
    target_id BIGINT NOT NULL,
    reason VARCHAR(255) NOT NULL,
    description TEXT,
    status VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE modification_histories (
    id BIGSERIAL PRIMARY KEY,
    family_tree_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    action_type VARCHAR(255),
    entity_type VARCHAR(255),
    entity_id BIGINT,
    old_value TEXT,
    new_value TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- ============ THONG BAO ============

CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    content TEXT,
    type VARCHAR(255),
    status VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE notification_deliveries (
    id BIGSERIAL PRIMARY KEY,
    notification_id BIGINT NOT NULL,
    channel VARCHAR(255),
    status VARCHAR(255),
    sent_at TIMESTAMP,
    failure_reason VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE notification_preferences (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    event_type VARCHAR(255),
    channel VARCHAR(255),
    enabled BOOLEAN,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE notification_rules (
    id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL,
    name VARCHAR(255),
    trigger_before_minutes INTEGER,
    channel VARCHAR(255),
    template TEXT,
    enabled BOOLEAN,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- ============ THANH TOAN ============

CREATE TABLE subscriptions (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(255) NOT NULL UNIQUE,
    description TEXT,
    price NUMERIC(19, 2),
    currency VARCHAR(255),
    duration_days INTEGER,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE subscription_orders (
    id BIGSERIAL PRIMARY KEY,
    buyer_id BIGINT NOT NULL,
    subscription_id BIGINT NOT NULL,
    order_code VARCHAR(255) NOT NULL UNIQUE,
    amount NUMERIC(19, 2),
    currency VARCHAR(255),
    status VARCHAR(255),
    started_at TIMESTAMP,
    expired_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE subscription_properties (
    id BIGSERIAL PRIMARY KEY,
    subscription_id BIGINT NOT NULL,
    property_key VARCHAR(255) NOT NULL,
    property_value TEXT,
    description VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE donations (
    id BIGSERIAL PRIMARY KEY,
    donor_id BIGINT NOT NULL,
    clan_id BIGINT NOT NULL,
    event_id BIGINT,
    amount NUMERIC(19, 2) NOT NULL,
    currency VARCHAR(255),
    message VARCHAR(255),
    status VARCHAR(255),
    donated_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- ============ AUDIT ============

CREATE TABLE audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_id BIGINT,
    action VARCHAR(255),
    entity_type VARCHAR(255),
    entity_id BIGINT,
    details TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE security_logs (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    event_type VARCHAR(255),
    ip_address VARCHAR(255),
    user_agent VARCHAR(255),
    details TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- ============ FOREIGN KEYS ============

ALTER TABLE clans ADD CONSTRAINT fk_clans_owner FOREIGN KEY (owner_id) REFERENCES users (id);
ALTER TABLE clan_roles ADD CONSTRAINT fk_clan_roles_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE clan_memberships ADD CONSTRAINT fk_membership_user FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE clan_memberships ADD CONSTRAINT fk_membership_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE clan_memberships ADD CONSTRAINT fk_membership_role FOREIGN KEY (role_id) REFERENCES clan_roles (id);
ALTER TABLE clan_committee_terms ADD CONSTRAINT fk_term_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE clan_committee_memberships ADD CONSTRAINT fk_ccm_term FOREIGN KEY (term_id) REFERENCES clan_committee_terms (id);
ALTER TABLE clan_committee_memberships ADD CONSTRAINT fk_ccm_member FOREIGN KEY (member_id) REFERENCES users (id);
ALTER TABLE family_trees ADD CONSTRAINT fk_tree_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE family_members ADD CONSTRAINT fk_member_tree FOREIGN KEY (family_tree_id) REFERENCES family_trees (id);
ALTER TABLE family_members ADD CONSTRAINT fk_member_user FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE family_relationships ADD CONSTRAINT fk_rel_from FOREIGN KEY (from_member_id) REFERENCES family_members (id);
ALTER TABLE family_relationships ADD CONSTRAINT fk_rel_to FOREIGN KEY (to_member_id) REFERENCES family_members (id);
ALTER TABLE invitations ADD CONSTRAINT fk_inv_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE invitations ADD CONSTRAINT fk_inv_inviter FOREIGN KEY (inviter_id) REFERENCES users (id);
ALTER TABLE invitations ADD CONSTRAINT fk_inv_invitee FOREIGN KEY (invitee_id) REFERENCES users (id);
ALTER TABLE locations ADD CONSTRAINT fk_location_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE events ADD CONSTRAINT fk_event_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE events ADD CONSTRAINT fk_event_organizer FOREIGN KEY (organizer_id) REFERENCES users (id);
ALTER TABLE events ADD CONSTRAINT fk_event_member FOREIGN KEY (related_member_id) REFERENCES family_members (id);
ALTER TABLE events ADD CONSTRAINT fk_event_location FOREIGN KEY (location_id) REFERENCES locations (id);
ALTER TABLE clan_websites ADD CONSTRAINT fk_website_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE posts ADD CONSTRAINT fk_post_website FOREIGN KEY (website_id) REFERENCES clan_websites (id);
ALTER TABLE posts ADD CONSTRAINT fk_post_author FOREIGN KEY (author_id) REFERENCES users (id);
ALTER TABLE post_properties ADD CONSTRAINT fk_postprop_post FOREIGN KEY (post_id) REFERENCES posts (id);
ALTER TABLE media_albums ADD CONSTRAINT fk_album_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE media_assets ADD CONSTRAINT fk_asset_album FOREIGN KEY (album_id) REFERENCES media_albums (id);
ALTER TABLE media_assets ADD CONSTRAINT fk_asset_uploader FOREIGN KEY (uploader_id) REFERENCES users (id);
ALTER TABLE family_member_media ADD CONSTRAINT fk_fmm_member FOREIGN KEY (family_member_id) REFERENCES family_members (id);
ALTER TABLE family_member_media ADD CONSTRAINT fk_fmm_asset FOREIGN KEY (media_asset_id) REFERENCES media_assets (id);
ALTER TABLE event_media ADD CONSTRAINT fk_em_event FOREIGN KEY (event_id) REFERENCES events (id);
ALTER TABLE event_media ADD CONSTRAINT fk_em_asset FOREIGN KEY (media_asset_id) REFERENCES media_assets (id);
ALTER TABLE access_codes ADD CONSTRAINT fk_code_website FOREIGN KEY (website_id) REFERENCES clan_websites (id);
ALTER TABLE access_logs ADD CONSTRAINT fk_alog_code FOREIGN KEY (access_code_id) REFERENCES access_codes (id);
ALTER TABLE access_logs ADD CONSTRAINT fk_alog_user FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE restoration_requests ADD CONSTRAINT fk_rest_orig FOREIGN KEY (original_media_id) REFERENCES media_assets (id);
ALTER TABLE restoration_requests ADD CONSTRAINT fk_rest_restored FOREIGN KEY (restored_media_id) REFERENCES media_assets (id);
ALTER TABLE restoration_requests ADD CONSTRAINT fk_rest_requester FOREIGN KEY (requester_id) REFERENCES users (id);
ALTER TABLE change_proposals ADD CONSTRAINT fk_prop_user FOREIGN KEY (proposer_id) REFERENCES users (id);
ALTER TABLE change_proposals ADD CONSTRAINT fk_prop_tree FOREIGN KEY (family_tree_id) REFERENCES family_trees (id);
ALTER TABLE change_reviews ADD CONSTRAINT fk_rev_proposal FOREIGN KEY (proposal_id) REFERENCES change_proposals (id);
ALTER TABLE change_reviews ADD CONSTRAINT fk_rev_reviewer FOREIGN KEY (reviewer_id) REFERENCES users (id);
ALTER TABLE duplicate_suggestions ADD CONSTRAINT fk_dup_source FOREIGN KEY (source_member_id) REFERENCES family_members (id);
ALTER TABLE duplicate_suggestions ADD CONSTRAINT fk_dup_duplicate FOREIGN KEY (duplicate_member_id) REFERENCES family_members (id);
ALTER TABLE duplicate_suggestions ADD CONSTRAINT fk_dup_reviewer FOREIGN KEY (reviewer_id) REFERENCES users (id);
ALTER TABLE source_evidences ADD CONSTRAINT fk_ev_member FOREIGN KEY (family_member_id) REFERENCES family_members (id);
ALTER TABLE reports ADD CONSTRAINT fk_reporter FOREIGN KEY (reporter_id) REFERENCES users (id);
ALTER TABLE modification_histories ADD CONSTRAINT fk_hist_tree FOREIGN KEY (family_tree_id) REFERENCES family_trees (id);
ALTER TABLE modification_histories ADD CONSTRAINT fk_hist_actor FOREIGN KEY (actor_id) REFERENCES users (id);
ALTER TABLE notifications ADD CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE notification_deliveries ADD CONSTRAINT fk_delivery_notif FOREIGN KEY (notification_id) REFERENCES notifications (id);
ALTER TABLE notification_preferences ADD CONSTRAINT fk_pref_user FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE notification_rules ADD CONSTRAINT fk_rule_event FOREIGN KEY (event_id) REFERENCES events (id);
ALTER TABLE subscription_orders ADD CONSTRAINT fk_order_buyer FOREIGN KEY (buyer_id) REFERENCES users (id);
ALTER TABLE subscription_orders ADD CONSTRAINT fk_order_sub FOREIGN KEY (subscription_id) REFERENCES subscriptions (id);
ALTER TABLE subscription_properties ADD CONSTRAINT fk_subprop_sub FOREIGN KEY (subscription_id) REFERENCES subscriptions (id);
ALTER TABLE donations ADD CONSTRAINT fk_donation_donor FOREIGN KEY (donor_id) REFERENCES users (id);
ALTER TABLE donations ADD CONSTRAINT fk_donation_clan FOREIGN KEY (clan_id) REFERENCES clans (id);
ALTER TABLE donations ADD CONSTRAINT fk_donation_event FOREIGN KEY (event_id) REFERENCES events (id);
ALTER TABLE audit_logs ADD CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES users (id);
ALTER TABLE security_logs ADD CONSTRAINT fk_seclog_user FOREIGN KEY (user_id) REFERENCES users (id);
