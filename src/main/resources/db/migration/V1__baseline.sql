-- VietLineage final base, 2026-10-04; generated from model on PostgreSQL 17.10.
-- New databases only. Existing applied Flyway history must not be repaired to this checksum.
--
-- PostgreSQL database dump
--


-- Dumped from database version 17.10
-- Dumped by pg_dump version 17.10

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: access_codes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.access_codes (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    code character varying(255) NOT NULL,
    expires_at timestamp(6) without time zone,
    is_active boolean,
    max_uses integer,
    note character varying(255),
    used_count integer,
    website_id bigint NOT NULL
);


--
-- Name: access_codes_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.access_codes_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: access_codes_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.access_codes_id_seq OWNED BY public.access_codes.id;


--
-- Name: access_logs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.access_logs (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    accessed_at timestamp(6) without time zone,
    ip_address character varying(255),
    user_agent character varying(255),
    access_code_id bigint NOT NULL,
    user_id bigint
);


--
-- Name: access_logs_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.access_logs_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: access_logs_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.access_logs_id_seq OWNED BY public.access_logs.id;


--
-- Name: audit_logs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.audit_logs (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    action character varying(255),
    details text,
    entity_id bigint,
    entity_type character varying(255),
    actor_id bigint
);


--
-- Name: audit_logs_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.audit_logs_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: audit_logs_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.audit_logs_id_seq OWNED BY public.audit_logs.id;


--
-- Name: change_proposals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.change_proposals (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description text,
    payload_json text,
    status character varying(255),
    title character varying(255) NOT NULL,
    family_tree_id bigint NOT NULL,
    proposer_id bigint NOT NULL,
    action character varying(255),
    target_id bigint,
    version bigint DEFAULT 0 NOT NULL,
    other_member_id bigint,
    subject_member_id bigint,
    target_relationship_id bigint,
    CONSTRAINT change_proposals_action_check CHECK (((action)::text = ANY ((ARRAY['PATCH_MEMBER'::character varying, 'CREATE_RELATIONSHIP'::character varying, 'PATCH_RELATIONSHIP'::character varying])::text[]))),
    CONSTRAINT change_proposals_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PENDING'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'CANCELLED'::character varying])::text[])))
);


--
-- Name: change_proposals_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.change_proposals_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: change_proposals_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.change_proposals_id_seq OWNED BY public.change_proposals.id;


--
-- Name: change_reviews; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.change_reviews (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    comment text,
    decision character varying(255),
    proposal_id bigint NOT NULL,
    reviewer_id bigint NOT NULL,
    final_proposal_id bigint,
    CONSTRAINT change_reviews_decision_check CHECK (((decision)::text = ANY ((ARRAY['APPROVED'::character varying, 'REJECTED'::character varying, 'REQUEST_CHANGES'::character varying])::text[])))
);


--
-- Name: change_reviews_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.change_reviews_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: change_reviews_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.change_reviews_id_seq OWNED BY public.change_reviews.id;


--
-- Name: clan_committee_memberships; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.clan_committee_memberships (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    end_date date,
    "position" character varying(255),
    start_date date,
    member_id bigint NOT NULL,
    term_id bigint NOT NULL
);


--
-- Name: clan_committee_memberships_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.clan_committee_memberships_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: clan_committee_memberships_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.clan_committee_memberships_id_seq OWNED BY public.clan_committee_memberships.id;


--
-- Name: clan_committee_terms; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.clan_committee_terms (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description character varying(255),
    term_end_date date,
    term_name character varying(255) NOT NULL,
    term_start_date date,
    clan_id bigint NOT NULL
);


--
-- Name: clan_committee_terms_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.clan_committee_terms_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: clan_committee_terms_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.clan_committee_terms_id_seq OWNED BY public.clan_committee_terms.id;


--
-- Name: clan_memberships; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.clan_memberships (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    joined_at timestamp(6) without time zone,
    status character varying(255),
    clan_id bigint NOT NULL,
    role_id bigint,
    user_id bigint NOT NULL,
    CONSTRAINT clan_memberships_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'PENDING'::character varying, 'INACTIVE'::character varying, 'REMOVED'::character varying, 'BANNED'::character varying])::text[])))
);


--
-- Name: clan_memberships_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.clan_memberships_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: clan_memberships_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.clan_memberships_id_seq OWNED BY public.clan_memberships.id;


--
-- Name: clan_roles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.clan_roles (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    code character varying(255) NOT NULL,
    description character varying(255),
    name character varying(255) NOT NULL,
    clan_id bigint NOT NULL,
    CONSTRAINT clan_roles_code_check CHECK (((code)::text = ANY ((ARRAY['LEADER'::character varying, 'CO_LEADER'::character varying, 'ELDER'::character varying, 'MEMBER'::character varying, 'GUEST'::character varying])::text[])))
);


--
-- Name: clan_roles_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.clan_roles_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: clan_roles_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.clan_roles_id_seq OWNED BY public.clan_roles.id;


--
-- Name: clan_websites; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.clan_websites (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description text,
    is_published boolean,
    slug character varying(255),
    theme character varying(255),
    title character varying(255),
    clan_id bigint NOT NULL
);


--
-- Name: clan_websites_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.clan_websites_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: clan_websites_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.clan_websites_id_seq OWNED BY public.clan_websites.id;


--
-- Name: clans; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.clans (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    avatar_url character varying(255),
    code character varying(255) NOT NULL,
    cover_url character varying(255),
    description character varying(255),
    name character varying(255) NOT NULL,
    owner_id bigint
);


--
-- Name: clans_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.clans_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: clans_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.clans_id_seq OWNED BY public.clans.id;


--
-- Name: donations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.donations (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    amount numeric(38,2) NOT NULL,
    currency character varying(255),
    donated_at timestamp(6) without time zone,
    message character varying(255),
    status character varying(255),
    clan_id bigint NOT NULL,
    donor_id bigint NOT NULL,
    event_id bigint,
    CONSTRAINT donations_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'SUCCESS'::character varying, 'FAILED'::character varying, 'REFUNDED'::character varying])::text[])))
);


--
-- Name: donations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.donations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: donations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.donations_id_seq OWNED BY public.donations.id;


--
-- Name: duplicate_suggestions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.duplicate_suggestions (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    confidence_score double precision,
    note character varying(255),
    status character varying(255),
    duplicate_member_id bigint NOT NULL,
    reviewer_id bigint,
    source_member_id bigint NOT NULL,
    CONSTRAINT duplicate_suggestions_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'CONFIRMED'::character varying, 'REJECTED'::character varying, 'MERGED'::character varying])::text[])))
);


--
-- Name: duplicate_suggestions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.duplicate_suggestions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: duplicate_suggestions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.duplicate_suggestions_id_seq OWNED BY public.duplicate_suggestions.id;


--
-- Name: email_verification_otps; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.email_verification_otps (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    attempts integer NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    otp_hash character varying(64) NOT NULL,
    used_at timestamp(6) with time zone,
    user_id bigint NOT NULL
);


--
-- Name: email_verification_otps_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.email_verification_otps_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: email_verification_otps_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.email_verification_otps_id_seq OWNED BY public.email_verification_otps.id;


--
-- Name: event_media; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.event_media (
    event_id bigint NOT NULL,
    media_asset_id bigint NOT NULL
);


--
-- Name: events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.events (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description text,
    end_time timestamp(6) without time zone,
    name character varying(255) NOT NULL,
    start_time timestamp(6) without time zone,
    clan_id bigint NOT NULL,
    location_id bigint,
    organizer_id bigint,
    related_member_id bigint,
    occurrence_key character varying(120),
    occurrence_year integer,
    occurrence_leap_month boolean,
    CONSTRAINT uk_events_occurrence_key UNIQUE (occurrence_key),
    CONSTRAINT ck_event_occurrence_metadata CHECK (
        (occurrence_key IS NULL AND occurrence_year IS NULL AND occurrence_leap_month IS NULL)
        OR (occurrence_key IS NOT NULL AND occurrence_year BETWEEN 1900 AND 2098
            AND occurrence_year IS NOT NULL AND occurrence_leap_month IS NOT NULL)),
    event_type character varying(32) DEFAULT 'OTHER' NOT NULL,
    status character varying(32) DEFAULT 'DRAFT' NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT ck_events_type CHECK (event_type IN ('MEMORIAL', 'CLAN_MEETING', 'CLAN_ACTIVITY', 'OTHER')),
    CONSTRAINT ck_events_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED')),
    CONSTRAINT ck_events_version CHECK (version >= 0),
    CONSTRAINT ck_events_published_time CHECK (status = 'DRAFT' OR
        (start_time IS NOT NULL AND (end_time IS NULL OR end_time > start_time)))
);


--
-- Name: events_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: events_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.events_id_seq OWNED BY public.events.id;


--
-- Name: family_member_media; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.family_member_media (
    family_member_id bigint NOT NULL,
    media_asset_id bigint NOT NULL
);


--
-- Name: family_members; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.family_members (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    archived boolean DEFAULT false NOT NULL,
    archived_at timestamp(6) without time zone,
    avatar_url character varying(255),
    biography text,
    birth_calendar character varying(255),
    birth_day integer,
    birth_leap_month boolean,
    birth_month integer,
    birth_precision character varying(255),
    birth_qualifier character varying(255),
    birth_range_end date,
    birth_range_start date,
    birth_raw_text character varying(255),
    birth_year integer,
    date_of_birth date,
    date_of_death date,
    death_calendar character varying(255),
    death_day integer,
    death_leap_month boolean,
    death_month integer,
    death_precision character varying(255),
    death_qualifier character varying(255),
    death_range_end date,
    death_range_start date,
    death_raw_text character varying(255),
    death_year integer,
    full_name character varying(255) NOT NULL,
    gender character varying(255),
    generation_level integer,
    hometown character varying(255),
    life_status character varying(255) DEFAULT 'UNKNOWN'::character varying NOT NULL,
    normalized_name character varying(255),
    unknown_name boolean DEFAULT false NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL,
    family_tree_id bigint NOT NULL,
    merged_into_id bigint,
    user_id bigint,
    folded_name character varying(255),
    normalized_hometown character varying(255),
    anniversary_calendar character varying(255),
    anniversary_day integer,
    anniversary_leap_month boolean,
    anniversary_month integer,
    anniversary_precision character varying(255),
    anniversary_qualifier character varying(255),
    anniversary_range_end date,
    anniversary_range_start date,
    anniversary_raw_text character varying(255),
    anniversary_year integer,
    direct_identifiers_removed boolean DEFAULT false NOT NULL,
    erasure_pending boolean DEFAULT false NOT NULL,
    identifiers_removed_at timestamp(6) without time zone,
    CONSTRAINT family_members_anniversary_calendar_check CHECK (((anniversary_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[]))),
    CONSTRAINT family_members_anniversary_precision_check CHECK (((anniversary_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_anniversary_qualifier_check CHECK (((anniversary_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_birth_calendar_check CHECK (((birth_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[]))),
    CONSTRAINT family_members_birth_precision_check CHECK (((birth_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_birth_qualifier_check CHECK (((birth_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_death_calendar_check CHECK (((death_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[]))),
    CONSTRAINT family_members_death_precision_check CHECK (((death_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_death_qualifier_check CHECK (((death_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_gender_check CHECK (((gender)::text = ANY ((ARRAY['MALE'::character varying, 'FEMALE'::character varying, 'OTHER'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_members_life_status_check CHECK (((life_status)::text = ANY ((ARRAY['ALIVE'::character varying, 'DECEASED'::character varying, 'UNKNOWN'::character varying, 'MISSING'::character varying])::text[]))),
    CONSTRAINT family_members_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);


--
-- Name: family_members_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.family_members_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: family_members_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.family_members_id_seq OWNED BY public.family_members.id;


--
-- Name: family_relationships; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.family_relationships (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    asserted_generations integer,
    canonical_key character varying(255),
    description character varying(255),
    episode character varying(100),
    parent_role character varying(255),
    parentage_kind character varying(255),
    partnership_state character varying(255),
    relationship_type character varying(255) NOT NULL,
    source_note character varying(2000),
    status character varying(255) DEFAULT 'DISPUTED'::character varying NOT NULL,
    valid_from_calendar character varying(255),
    valid_from_day integer,
    valid_from_leap_month boolean,
    valid_from_month integer,
    valid_from_precision character varying(255),
    valid_from_qualifier character varying(255),
    valid_from_range_end date,
    valid_from_range_start date,
    valid_from_raw_text character varying(255),
    valid_from_year integer,
    valid_until_calendar character varying(255),
    valid_until_day integer,
    valid_until_leap_month boolean,
    valid_until_month integer,
    valid_until_precision character varying(255),
    valid_until_qualifier character varying(255),
    valid_until_range_end date,
    valid_until_range_start date,
    valid_until_raw_text character varying(255),
    valid_until_year integer,
    version bigint DEFAULT 0 NOT NULL,
    visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL,
    family_tree_id bigint,
    from_member_id bigint NOT NULL,
    to_member_id bigint NOT NULL,
    CONSTRAINT family_relationships_check CHECK (((status <> 'ACCEPTED') OR (from_member_id <> to_member_id))),
    CONSTRAINT family_relationships_parent_role_check CHECK (((parent_role)::text = ANY ((ARRAY['FATHER'::character varying, 'MOTHER'::character varying, 'UNSPECIFIED'::character varying])::text[]))),
    CONSTRAINT family_relationships_parentage_kind_check CHECK (((parentage_kind)::text = ANY ((ARRAY['BIOLOGICAL'::character varying, 'ADOPTIVE'::character varying, 'LEGAL'::character varying])::text[]))),
    CONSTRAINT family_relationships_partnership_state_check CHECK (((partnership_state)::text = ANY ((ARRAY['ACTIVE'::character varying, 'DIVORCED'::character varying, 'SEPARATED'::character varying, 'WIDOWED'::character varying, 'ANNULLED'::character varying, 'ENDED'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_relationships_relationship_type_check CHECK (((relationship_type)::text = ANY ((ARRAY['PARENT_CHILD'::character varying, 'SPOUSE'::character varying, 'PARTNER'::character varying, 'GUARDIAN'::character varying, 'FOSTER_CARE'::character varying, 'SIBLING_ASSERTION'::character varying, 'ANCESTOR_ASSERTION'::character varying, 'ADOPTIVE_PARENT'::character varying, 'ADOPTIVE_CHILD'::character varying, 'SIBLING'::character varying, 'GRANDPARENT_GRANDCHILD'::character varying, 'OTHER'::character varying])::text[]))),
    CONSTRAINT family_relationships_status_check CHECK (((status)::text = ANY ((ARRAY['PROPOSED'::character varying, 'ACCEPTED'::character varying, 'DISPUTED'::character varying, 'REJECTED'::character varying])::text[]))),
    CONSTRAINT family_relationships_valid_from_calendar_check CHECK (((valid_from_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[]))),
    CONSTRAINT family_relationships_valid_from_precision_check CHECK (((valid_from_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_relationships_valid_from_qualifier_check CHECK (((valid_from_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_relationships_valid_until_calendar_check CHECK (((valid_until_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[]))),
    CONSTRAINT family_relationships_valid_until_precision_check CHECK (((valid_until_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_relationships_valid_until_qualifier_check CHECK (((valid_until_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[]))),
    CONSTRAINT family_relationships_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);


--
-- Name: family_relationships_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.family_relationships_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: family_relationships_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.family_relationships_id_seq OWNED BY public.family_relationships.id;


--
-- Name: family_trees; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.family_trees (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    avatar_url character varying(255),
    description text,
    kinship_policy character varying(255) DEFAULT 'DESCRIPTIVE'::character varying NOT NULL,
    kinship_vocabulary character varying(32) DEFAULT 'NORTHERN'::character varying NOT NULL,
    kinship_junior_address character varying(16) DEFAULT 'CHAU'::character varying NOT NULL,
    name character varying(255) NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    clan_id bigint NOT NULL,
    anniversary_day30policy character varying(255) DEFAULT 'UNSPECIFIED'::character varying NOT NULL,
    anniversary_leap_policy character varying(255) DEFAULT 'UNSPECIFIED'::character varying NOT NULL,
    CONSTRAINT family_trees_anniversary_day30policy_check CHECK (((anniversary_day30policy)::text = ANY ((ARRAY['UNSPECIFIED'::character varying, 'EXACT_ONLY'::character varying, 'LAST_DAY'::character varying])::text[]))),
    CONSTRAINT family_trees_anniversary_leap_policy_check CHECK (((anniversary_leap_policy)::text = ANY ((ARRAY['UNSPECIFIED'::character varying, 'LEAP_ONLY'::character varying, 'REGULAR_MONTH'::character varying, 'BOTH'::character varying])::text[]))),
    CONSTRAINT family_trees_kinship_policy_check CHECK (((kinship_policy)::text = ANY ((ARRAY['DESCRIPTIVE'::character varying, 'PARENT_ORDER'::character varying, 'AGE_ORDER'::character varying])::text[]))),
    CONSTRAINT ck_family_trees_kinship_vocabulary CHECK (kinship_vocabulary IN ('NORTHERN', 'CENTRAL', 'SOUTHERN')),
    CONSTRAINT ck_family_trees_kinship_junior_address CHECK (kinship_junior_address IN ('CHAU', 'CON'))
);

CREATE TABLE public.family_tree_kinship_terms (
    tree_id bigint NOT NULL,
    term_code character varying(64) NOT NULL,
    label character varying(40) NOT NULL,
    CONSTRAINT family_tree_kinship_terms_pkey PRIMARY KEY (tree_id, term_code),
    CONSTRAINT ck_family_tree_kinship_terms_code CHECK (term_code IN (
        'PATERNAL_OLDER_BROTHER', 'PATERNAL_YOUNGER_BROTHER',
        'PATERNAL_OLDER_SISTER', 'PATERNAL_YOUNGER_SISTER',
        'MATERNAL_OLDER_BROTHER', 'MATERNAL_YOUNGER_BROTHER',
        'MATERNAL_OLDER_SISTER', 'MATERNAL_YOUNGER_SISTER',
        'PATERNAL_OLDER_BROTHER_SPOUSE', 'PATERNAL_YOUNGER_BROTHER_SPOUSE',
        'PATERNAL_OLDER_SISTER_SPOUSE', 'PATERNAL_YOUNGER_SISTER_SPOUSE',
        'MATERNAL_OLDER_BROTHER_SPOUSE', 'MATERNAL_YOUNGER_BROTHER_SPOUSE',
        'MATERNAL_OLDER_SISTER_SPOUSE', 'MATERNAL_YOUNGER_SISTER_SPOUSE')),
    CONSTRAINT ck_family_tree_kinship_terms_label CHECK (
        length(btrim(label)) > 0 AND label !~ '[[:cntrl:]<>]')
);


--
-- Name: family_trees_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.family_trees_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: family_trees_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.family_trees_id_seq OWNED BY public.family_trees.id;


--
-- Name: invitations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.invitations (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    expired_at timestamp(6) without time zone,
    invite_code character varying(255) NOT NULL,
    invitee_email character varying(255) NOT NULL,
    status character varying(255),
    trusted_issuance boolean DEFAULT false NOT NULL,
    clan_id bigint NOT NULL,
    invitee_id bigint,
    inviter_id bigint NOT NULL,
    CONSTRAINT invitations_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACCEPTED'::character varying, 'DECLINED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))
);


--
-- Name: invitations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.invitations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: invitations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.invitations_id_seq OWNED BY public.invitations.id;


--
-- Name: locations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.locations (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    address character varying(255),
    commune character varying(255),
    description character varying(255),
    district character varying(255),
    latitude double precision,
    location_type character varying(32) NOT NULL,
    longitude double precision,
    name character varying(255) NOT NULL,
    province character varying(255),
    visibility character varying(16) NOT NULL,
    clan_id bigint NOT NULL,
    CONSTRAINT locations_location_type_check CHECK (((location_type)::text = ANY ((ARRAY['ANCESTRAL_HOUSE'::character varying, 'CLAN_TEMPLE'::character varying, 'CEMETERY'::character varying, 'HISTORICAL_SITE'::character varying, 'OTHER'::character varying])::text[]))),
    CONSTRAINT locations_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['PUBLIC'::character varying, 'MEMBERS_ONLY'::character varying, 'PRIVATE'::character varying])::text[])))
);


--
-- Name: locations_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.locations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: locations_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.locations_id_seq OWNED BY public.locations.id;


--
-- Name: media_albums; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.media_albums (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    cover_url character varying(255),
    description character varying(255),
    name character varying(255) NOT NULL,
    clan_id bigint NOT NULL
);


--
-- Name: media_albums_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.media_albums_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: media_albums_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.media_albums_id_seq OWNED BY public.media_albums.id;


--
-- Name: media_assets; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.media_assets (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    caption character varying(255),
    file_size bigint,
    file_url character varying(255),
    media_type character varying(255),
    mime_type character varying(255),
    thumbnail_url character varying(255),
    album_id bigint,
    uploader_id bigint,
    CONSTRAINT media_assets_media_type_check CHECK (((media_type)::text = ANY ((ARRAY['IMAGE'::character varying, 'VIDEO'::character varying, 'AUDIO'::character varying, 'DOCUMENT'::character varying, 'OTHER'::character varying])::text[])))
);


--
-- Name: media_assets_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.media_assets_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: media_assets_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.media_assets_id_seq OWNED BY public.media_assets.id;


--
-- Name: member_account_links; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.member_account_links (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    confirmed_at timestamp(6) without time zone,
    revoked_at timestamp(6) without time zone,
    status character varying(255) NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    confirmed_member_id bigint,
    confirmed_user_id bigint,
    family_tree_id bigint NOT NULL,
    member_id bigint NOT NULL,
    proposed_by_id bigint NOT NULL,
    revoked_by_id bigint,
    target_user_id bigint NOT NULL,
    CONSTRAINT member_account_links_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'CONFIRMED'::character varying, 'REVOKED'::character varying])::text[])))
);


--
-- Name: member_account_links_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.member_account_links_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: member_account_links_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.member_account_links_id_seq OWNED BY public.member_account_links.id;


--
-- Name: member_merge_records; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.member_merge_records (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    after_json text,
    before_json text,
    actor_id bigint NOT NULL,
    family_tree_id bigint NOT NULL,
    source_member_id bigint NOT NULL,
    target_member_id bigint NOT NULL
);


--
-- Name: member_merge_records_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.member_merge_records_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: member_merge_records_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.member_merge_records_id_seq OWNED BY public.member_merge_records.id;


--
-- Name: member_names; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.member_names (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    name_type character varying(50) NOT NULL,
    normalized_value character varying(255) NOT NULL,
    name_value character varying(255) NOT NULL,
    visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL,
    member_id bigint NOT NULL,
    source_note text,
    CONSTRAINT member_names_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);


--
-- Name: member_names_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.member_names_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: member_names_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.member_names_id_seq OWNED BY public.member_names.id;


--
-- Name: member_privacy_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.member_privacy_requests (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    completed_at timestamp(6) without time zone,
    external_copies_attested boolean NOT NULL,
    purge_not_before timestamp(6) without time zone,
    reason character varying(2000),
    status character varying(255) NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    family_tree_id bigint NOT NULL,
    member_id bigint NOT NULL,
    requester_id bigint NOT NULL,
    reviewer_id bigint,
    CONSTRAINT member_privacy_requests_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'PROCESSING'::character varying, 'REQUIRES_MANUAL_REVIEW'::character varying, 'COMPLETED'::character varying])::text[])))
);


--
-- Name: member_privacy_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.member_privacy_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: member_privacy_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.member_privacy_requests_id_seq OWNED BY public.member_privacy_requests.id;


--
-- Name: modification_histories; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.modification_histories (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    action_type character varying(255),
    entity_id bigint,
    entity_type character varying(255),
    new_value text,
    old_value text,
    actor_id bigint NOT NULL,
    family_tree_id bigint NOT NULL
);


--
-- Name: modification_histories_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.modification_histories_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: modification_histories_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.modification_histories_id_seq OWNED BY public.modification_histories.id;


--
-- Name: notification_deliveries; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notification_deliveries (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    channel character varying(255),
    failure_reason character varying(255),
    sent_at timestamp(6) without time zone,
    status character varying(255),
    notification_id bigint NOT NULL,
    CONSTRAINT notification_deliveries_channel_check CHECK (((channel)::text = ANY ((ARRAY['IN_APP'::character varying, 'EMAIL'::character varying, 'PUSH'::character varying, 'SMS'::character varying])::text[]))),
    CONSTRAINT notification_deliveries_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'SENT'::character varying, 'FAILED'::character varying, 'READ'::character varying])::text[])))
);


--
-- Name: notification_deliveries_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.notification_deliveries_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: notification_deliveries_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.notification_deliveries_id_seq OWNED BY public.notification_deliveries.id;


--
-- Name: notification_preferences; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notification_preferences (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    channel character varying(255),
    enabled boolean,
    event_type character varying(255),
    user_id bigint NOT NULL,
    CONSTRAINT uk_notification_preferences_user_type_channel UNIQUE (user_id, event_type, channel),
    CONSTRAINT notification_preferences_channel_check CHECK (((channel)::text = ANY ((ARRAY['IN_APP'::character varying, 'EMAIL'::character varying, 'PUSH'::character varying, 'SMS'::character varying])::text[])))
);


--
-- Name: notification_preferences_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.notification_preferences_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: notification_preferences_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.notification_preferences_id_seq OWNED BY public.notification_preferences.id;


--
-- Name: notification_rules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notification_rules (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    channel character varying(255),
    enabled boolean,
    name character varying(255),
    template text,
    trigger_before_minutes integer,
    event_id bigint NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT ck_notification_rule_version CHECK (version >= 0),
    CONSTRAINT notification_rules_channel_check CHECK (((channel)::text = ANY ((ARRAY['IN_APP'::character varying, 'EMAIL'::character varying, 'PUSH'::character varying, 'SMS'::character varying])::text[])))
);


--
-- Name: notification_rules_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.notification_rules_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: notification_rules_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.notification_rules_id_seq OWNED BY public.notification_rules.id;


--
-- Name: notifications; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notifications (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    content text,
    status character varying(255),
    title character varying(255) NOT NULL,
    type character varying(255),
    user_id bigint NOT NULL,
    CONSTRAINT notifications_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'SENT'::character varying, 'FAILED'::character varying, 'READ'::character varying])::text[])))
);


--
-- Name: notifications_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.notifications_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: notifications_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.notifications_id_seq OWNED BY public.notifications.id;


--
-- Name: password_reset_otps; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.password_reset_otps (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    attempts integer NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    otp_hash character varying(64) NOT NULL,
    used_at timestamp(6) with time zone,
    user_id bigint NOT NULL
);


--
-- Name: password_reset_otps_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.password_reset_otps_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: password_reset_otps_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.password_reset_otps_id_seq OWNED BY public.password_reset_otps.id;


--
-- Name: password_reset_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.password_reset_tokens (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    token_hash character varying(64) NOT NULL,
    used_at timestamp(6) with time zone,
    user_id bigint NOT NULL
);


--
-- Name: password_reset_tokens_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.password_reset_tokens_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: password_reset_tokens_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.password_reset_tokens_id_seq OWNED BY public.password_reset_tokens.id;


--
-- Name: phone_verification_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.phone_verification_requests (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    pending_phone character varying(20),
    request_id character varying(36),
    send_count integer NOT NULL,
    sent_at timestamp(6) with time zone NOT NULL,
    status character varying(20) NOT NULL,
    window_start timestamp(6) with time zone NOT NULL,
    user_id bigint NOT NULL,
    CONSTRAINT phone_verification_requests_status_check CHECK (((status)::text = ANY ((ARRAY['RESERVED'::character varying, 'SENT'::character varying, 'FAILED'::character varying])::text[])))
);


--
-- Name: phone_verification_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.phone_verification_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: phone_verification_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.phone_verification_requests_id_seq OWNED BY public.phone_verification_requests.id;


--
-- Name: post_properties; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.post_properties (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    property_key character varying(255) NOT NULL,
    property_value text,
    post_id bigint NOT NULL
);


--
-- Name: post_properties_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.post_properties_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: post_properties_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.post_properties_id_seq OWNED BY public.post_properties.id;


--
-- Name: posts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.posts (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    content text,
    cover_image_url character varying(255),
    excerpt character varying(255),
    slug character varying(255),
    status character varying(255),
    title character varying(255) NOT NULL,
    author_id bigint NOT NULL,
    website_id bigint NOT NULL,
    CONSTRAINT posts_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying, 'HIDDEN'::character varying, 'DELETED'::character varying])::text[])))
);


--
-- Name: posts_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.posts_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: posts_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.posts_id_seq OWNED BY public.posts.id;


--
-- Name: refresh_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.refresh_tokens (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    family_id character varying(36) NOT NULL,
    jti character varying(255) NOT NULL,
    replaced_by_token_hash character varying(64),
    revoked_at timestamp(6) with time zone,
    token_hash character varying(64) NOT NULL,
    user_id bigint NOT NULL
);


--
-- Name: refresh_tokens_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.refresh_tokens_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: refresh_tokens_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.refresh_tokens_id_seq OWNED BY public.refresh_tokens.id;


--
-- Name: relationship_evidences; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.relationship_evidences (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    evidence_id bigint NOT NULL,
    relationship_id bigint NOT NULL
);


--
-- Name: relationship_evidences_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.relationship_evidences_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: relationship_evidences_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.relationship_evidences_id_seq OWNED BY public.relationship_evidences.id;


--
-- Name: reports; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.reports (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description text,
    reason character varying(255) NOT NULL,
    status character varying(255),
    target_id bigint NOT NULL,
    target_type character varying(255) NOT NULL,
    reporter_id bigint NOT NULL,
    CONSTRAINT reports_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'REVIEWING'::character varying, 'RESOLVED'::character varying, 'REJECTED'::character varying])::text[])))
);


--
-- Name: reports_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.reports_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: reports_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.reports_id_seq OWNED BY public.reports.id;


--
-- Name: restoration_requests; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.restoration_requests (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    note text,
    requested_at timestamp(6) without time zone,
    result_note text,
    status character varying(255),
    original_media_id bigint NOT NULL,
    requester_id bigint,
    restored_media_id bigint,
    CONSTRAINT restoration_requests_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'PROCESSING'::character varying, 'DONE'::character varying, 'REJECTED'::character varying])::text[])))
);


--
-- Name: restoration_requests_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.restoration_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: restoration_requests_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.restoration_requests_id_seq OWNED BY public.restoration_requests.id;


--
-- Name: security_logs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.security_logs (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    details text,
    event_type character varying(255),
    ip_address character varying(255),
    user_agent character varying(255),
    user_id bigint NOT NULL
);


--
-- Name: security_logs_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.security_logs_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: security_logs_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.security_logs_id_seq OWNED BY public.security_logs.id;


--
-- Name: sibling_order_assertions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sibling_order_assertions (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    source_note character varying(2000) NOT NULL,
    visibility character varying(255) NOT NULL,
    older_member_id bigint NOT NULL,
    parent_id bigint NOT NULL,
    younger_member_id bigint NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT sibling_order_assertions_check CHECK ((older_member_id <> younger_member_id)),
    CONSTRAINT sibling_order_assertions_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);


--
-- Name: sibling_order_assertions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sibling_order_assertions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sibling_order_assertions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sibling_order_assertions_id_seq OWNED BY public.sibling_order_assertions.id;


--
-- Name: source_evidences; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.source_evidences (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description text,
    file_url character varying(255),
    source_type character varying(255),
    source_url character varying(255),
    title character varying(255) NOT NULL,
    family_member_id bigint NOT NULL,
    file_content_type character varying(255),
    file_size bigint,
    file_verified_at timestamp(6) without time zone,
    private_object_key character varying(512),
    version bigint DEFAULT 0 NOT NULL,
    visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL,
    checked_by_id bigint,
    provided_by_id bigint,
    CONSTRAINT source_evidences_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);


--
-- Name: source_evidences_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.source_evidences_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: source_evidences_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.source_evidences_id_seq OWNED BY public.source_evidences.id;


--
-- Name: subscription_orders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.subscription_orders (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    amount numeric(38,2),
    currency character varying(255),
    expired_at timestamp(6) without time zone,
    order_code character varying(255) NOT NULL,
    started_at timestamp(6) without time zone,
    status character varying(255),
    buyer_id bigint NOT NULL,
    subscription_id bigint NOT NULL,
    CONSTRAINT subscription_orders_status_check CHECK (((status)::text = ANY ((ARRAY['TRIAL'::character varying, 'ACTIVE'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying, 'PENDING'::character varying])::text[])))
);


--
-- Name: subscription_orders_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.subscription_orders_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: subscription_orders_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.subscription_orders_id_seq OWNED BY public.subscription_orders.id;


--
-- Name: subscription_properties; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.subscription_properties (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    description character varying(255),
    property_key character varying(255) NOT NULL,
    property_value text,
    subscription_id bigint NOT NULL
);


--
-- Name: subscription_properties_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.subscription_properties_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: subscription_properties_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.subscription_properties_id_seq OWNED BY public.subscription_properties.id;


--
-- Name: subscriptions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.subscriptions (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    code character varying(255) NOT NULL,
    currency character varying(255),
    description text,
    duration_days integer,
    name character varying(255) NOT NULL,
    price numeric(38,2)
);


--
-- Name: subscriptions_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.subscriptions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: subscriptions_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.subscriptions_id_seq OWNED BY public.subscriptions.id;


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    avatar_url character varying(255),
    email character varying(255) NOT NULL,
    email_verified boolean DEFAULT true NOT NULL,
    full_name character varying(255),
    google_subject character varying(255),
    password_changed_at timestamp(6) with time zone,
    password_hash character varying(255) NOT NULL,
    phone character varying(255),
    phone_verified boolean DEFAULT false NOT NULL,
    status character varying(255),
    verified_phone character varying(20),
    CONSTRAINT users_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying, 'PENDING'::character varying, 'BANNED'::character varying])::text[])))
);


--
-- Name: users_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: users_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.users_id_seq OWNED BY public.users.id;


--
-- Name: access_codes id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_codes ALTER COLUMN id SET DEFAULT nextval('public.access_codes_id_seq'::regclass);


--
-- Name: access_logs id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_logs ALTER COLUMN id SET DEFAULT nextval('public.access_logs_id_seq'::regclass);


--
-- Name: audit_logs id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit_logs ALTER COLUMN id SET DEFAULT nextval('public.audit_logs_id_seq'::regclass);


--
-- Name: change_proposals id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals ALTER COLUMN id SET DEFAULT nextval('public.change_proposals_id_seq'::regclass);


--
-- Name: change_reviews id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_reviews ALTER COLUMN id SET DEFAULT nextval('public.change_reviews_id_seq'::regclass);


--
-- Name: clan_committee_memberships id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_memberships ALTER COLUMN id SET DEFAULT nextval('public.clan_committee_memberships_id_seq'::regclass);


--
-- Name: clan_committee_terms id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_terms ALTER COLUMN id SET DEFAULT nextval('public.clan_committee_terms_id_seq'::regclass);


--
-- Name: clan_memberships id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_memberships ALTER COLUMN id SET DEFAULT nextval('public.clan_memberships_id_seq'::regclass);


--
-- Name: clan_roles id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_roles ALTER COLUMN id SET DEFAULT nextval('public.clan_roles_id_seq'::regclass);


--
-- Name: clan_websites id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_websites ALTER COLUMN id SET DEFAULT nextval('public.clan_websites_id_seq'::regclass);


--
-- Name: clans id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clans ALTER COLUMN id SET DEFAULT nextval('public.clans_id_seq'::regclass);


--
-- Name: donations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.donations ALTER COLUMN id SET DEFAULT nextval('public.donations_id_seq'::regclass);


--
-- Name: duplicate_suggestions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.duplicate_suggestions ALTER COLUMN id SET DEFAULT nextval('public.duplicate_suggestions_id_seq'::regclass);


--
-- Name: email_verification_otps id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.email_verification_otps ALTER COLUMN id SET DEFAULT nextval('public.email_verification_otps_id_seq'::regclass);


--
-- Name: events id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.events ALTER COLUMN id SET DEFAULT nextval('public.events_id_seq'::regclass);


--
-- Name: family_members id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_members ALTER COLUMN id SET DEFAULT nextval('public.family_members_id_seq'::regclass);


--
-- Name: family_relationships id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_relationships ALTER COLUMN id SET DEFAULT nextval('public.family_relationships_id_seq'::regclass);


--
-- Name: family_trees id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_trees ALTER COLUMN id SET DEFAULT nextval('public.family_trees_id_seq'::regclass);


--
-- Name: invitations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitations ALTER COLUMN id SET DEFAULT nextval('public.invitations_id_seq'::regclass);


--
-- Name: locations id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.locations ALTER COLUMN id SET DEFAULT nextval('public.locations_id_seq'::regclass);


--
-- Name: media_albums id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_albums ALTER COLUMN id SET DEFAULT nextval('public.media_albums_id_seq'::regclass);


--
-- Name: media_assets id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_assets ALTER COLUMN id SET DEFAULT nextval('public.media_assets_id_seq'::regclass);


--
-- Name: member_account_links id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links ALTER COLUMN id SET DEFAULT nextval('public.member_account_links_id_seq'::regclass);


--
-- Name: member_merge_records id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_merge_records ALTER COLUMN id SET DEFAULT nextval('public.member_merge_records_id_seq'::regclass);


--
-- Name: member_names id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_names ALTER COLUMN id SET DEFAULT nextval('public.member_names_id_seq'::regclass);


--
-- Name: member_privacy_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_privacy_requests ALTER COLUMN id SET DEFAULT nextval('public.member_privacy_requests_id_seq'::regclass);


--
-- Name: modification_histories id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modification_histories ALTER COLUMN id SET DEFAULT nextval('public.modification_histories_id_seq'::regclass);


--
-- Name: notification_deliveries id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_deliveries ALTER COLUMN id SET DEFAULT nextval('public.notification_deliveries_id_seq'::regclass);


--
-- Name: notification_preferences id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_preferences ALTER COLUMN id SET DEFAULT nextval('public.notification_preferences_id_seq'::regclass);


--
-- Name: notification_rules id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_rules ALTER COLUMN id SET DEFAULT nextval('public.notification_rules_id_seq'::regclass);


--
-- Name: notifications id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications ALTER COLUMN id SET DEFAULT nextval('public.notifications_id_seq'::regclass);


--
-- Name: password_reset_otps id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_otps ALTER COLUMN id SET DEFAULT nextval('public.password_reset_otps_id_seq'::regclass);


--
-- Name: password_reset_tokens id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens ALTER COLUMN id SET DEFAULT nextval('public.password_reset_tokens_id_seq'::regclass);


--
-- Name: phone_verification_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.phone_verification_requests ALTER COLUMN id SET DEFAULT nextval('public.phone_verification_requests_id_seq'::regclass);


--
-- Name: post_properties id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.post_properties ALTER COLUMN id SET DEFAULT nextval('public.post_properties_id_seq'::regclass);


--
-- Name: posts id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.posts ALTER COLUMN id SET DEFAULT nextval('public.posts_id_seq'::regclass);


--
-- Name: refresh_tokens id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens ALTER COLUMN id SET DEFAULT nextval('public.refresh_tokens_id_seq'::regclass);


--
-- Name: relationship_evidences id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.relationship_evidences ALTER COLUMN id SET DEFAULT nextval('public.relationship_evidences_id_seq'::regclass);


--
-- Name: reports id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reports ALTER COLUMN id SET DEFAULT nextval('public.reports_id_seq'::regclass);


--
-- Name: restoration_requests id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.restoration_requests ALTER COLUMN id SET DEFAULT nextval('public.restoration_requests_id_seq'::regclass);


--
-- Name: security_logs id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.security_logs ALTER COLUMN id SET DEFAULT nextval('public.security_logs_id_seq'::regclass);


--
-- Name: sibling_order_assertions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sibling_order_assertions ALTER COLUMN id SET DEFAULT nextval('public.sibling_order_assertions_id_seq'::regclass);


--
-- Name: source_evidences id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.source_evidences ALTER COLUMN id SET DEFAULT nextval('public.source_evidences_id_seq'::regclass);


--
-- Name: subscription_orders id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_orders ALTER COLUMN id SET DEFAULT nextval('public.subscription_orders_id_seq'::regclass);


--
-- Name: subscription_properties id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_properties ALTER COLUMN id SET DEFAULT nextval('public.subscription_properties_id_seq'::regclass);


--
-- Name: subscriptions id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscriptions ALTER COLUMN id SET DEFAULT nextval('public.subscriptions_id_seq'::regclass);


--
-- Name: users id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users ALTER COLUMN id SET DEFAULT nextval('public.users_id_seq'::regclass);


--
-- Name: access_codes access_codes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_codes
    ADD CONSTRAINT access_codes_pkey PRIMARY KEY (id);


--
-- Name: access_logs access_logs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_logs
    ADD CONSTRAINT access_logs_pkey PRIMARY KEY (id);


--
-- Name: audit_logs audit_logs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit_logs
    ADD CONSTRAINT audit_logs_pkey PRIMARY KEY (id);


--
-- Name: change_proposals change_proposals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals
    ADD CONSTRAINT change_proposals_pkey PRIMARY KEY (id);


--
-- Name: change_reviews change_reviews_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_reviews
    ADD CONSTRAINT change_reviews_pkey PRIMARY KEY (id);


--
-- Name: clan_committee_memberships clan_committee_memberships_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_memberships
    ADD CONSTRAINT clan_committee_memberships_pkey PRIMARY KEY (id);


--
-- Name: clan_committee_terms clan_committee_terms_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_terms
    ADD CONSTRAINT clan_committee_terms_pkey PRIMARY KEY (id);


--
-- Name: clan_memberships clan_memberships_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_memberships
    ADD CONSTRAINT clan_memberships_pkey PRIMARY KEY (id);


--
-- Name: clan_roles clan_roles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_roles
    ADD CONSTRAINT clan_roles_pkey PRIMARY KEY (id);


--
-- Name: clan_websites clan_websites_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_websites
    ADD CONSTRAINT clan_websites_pkey PRIMARY KEY (id);


--
-- Name: clans clans_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clans
    ADD CONSTRAINT clans_pkey PRIMARY KEY (id);


--
-- Name: donations donations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.donations
    ADD CONSTRAINT donations_pkey PRIMARY KEY (id);


--
-- Name: duplicate_suggestions duplicate_suggestions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.duplicate_suggestions
    ADD CONSTRAINT duplicate_suggestions_pkey PRIMARY KEY (id);


--
-- Name: email_verification_otps email_verification_otps_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.email_verification_otps
    ADD CONSTRAINT email_verification_otps_pkey PRIMARY KEY (id);


--
-- Name: events events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.events
    ADD CONSTRAINT events_pkey PRIMARY KEY (id);


--
-- Name: family_members family_members_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_members
    ADD CONSTRAINT family_members_pkey PRIMARY KEY (id);


--
-- Name: family_relationships family_relationships_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_relationships
    ADD CONSTRAINT family_relationships_pkey PRIMARY KEY (id);


--
-- Name: family_trees family_trees_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_trees
    ADD CONSTRAINT family_trees_pkey PRIMARY KEY (id);


--
-- Name: invitations invitations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitations
    ADD CONSTRAINT invitations_pkey PRIMARY KEY (id);


--
-- Name: locations locations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.locations
    ADD CONSTRAINT locations_pkey PRIMARY KEY (id);


--
-- Name: media_albums media_albums_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_albums
    ADD CONSTRAINT media_albums_pkey PRIMARY KEY (id);


--
-- Name: media_assets media_assets_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_assets
    ADD CONSTRAINT media_assets_pkey PRIMARY KEY (id);


--
-- Name: member_account_links member_account_links_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT member_account_links_pkey PRIMARY KEY (id);


--
-- Name: member_merge_records member_merge_records_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_merge_records
    ADD CONSTRAINT member_merge_records_pkey PRIMARY KEY (id);


--
-- Name: member_names member_names_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_names
    ADD CONSTRAINT member_names_pkey PRIMARY KEY (id);


--
-- Name: member_privacy_requests member_privacy_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_privacy_requests
    ADD CONSTRAINT member_privacy_requests_pkey PRIMARY KEY (id);


--
-- Name: modification_histories modification_histories_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modification_histories
    ADD CONSTRAINT modification_histories_pkey PRIMARY KEY (id);


--
-- Name: notification_deliveries notification_deliveries_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_deliveries
    ADD CONSTRAINT notification_deliveries_pkey PRIMARY KEY (id);


--
-- Name: notification_preferences notification_preferences_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_preferences
    ADD CONSTRAINT notification_preferences_pkey PRIMARY KEY (id);


--
-- Name: notification_rules notification_rules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_rules
    ADD CONSTRAINT notification_rules_pkey PRIMARY KEY (id);


--
-- Name: notifications notifications_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_pkey PRIMARY KEY (id);


--
-- Name: password_reset_otps password_reset_otps_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_otps
    ADD CONSTRAINT password_reset_otps_pkey PRIMARY KEY (id);


--
-- Name: password_reset_tokens password_reset_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens
    ADD CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id);


--
-- Name: phone_verification_requests phone_verification_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.phone_verification_requests
    ADD CONSTRAINT phone_verification_requests_pkey PRIMARY KEY (id);


--
-- Name: post_properties post_properties_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.post_properties
    ADD CONSTRAINT post_properties_pkey PRIMARY KEY (id);


--
-- Name: posts posts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.posts
    ADD CONSTRAINT posts_pkey PRIMARY KEY (id);


--
-- Name: refresh_tokens refresh_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT refresh_tokens_pkey PRIMARY KEY (id);


--
-- Name: relationship_evidences relationship_evidences_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.relationship_evidences
    ADD CONSTRAINT relationship_evidences_pkey PRIMARY KEY (id);


--
-- Name: reports reports_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reports
    ADD CONSTRAINT reports_pkey PRIMARY KEY (id);


--
-- Name: restoration_requests restoration_requests_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.restoration_requests
    ADD CONSTRAINT restoration_requests_pkey PRIMARY KEY (id);


--
-- Name: security_logs security_logs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.security_logs
    ADD CONSTRAINT security_logs_pkey PRIMARY KEY (id);


--
-- Name: sibling_order_assertions sibling_order_assertions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sibling_order_assertions
    ADD CONSTRAINT sibling_order_assertions_pkey PRIMARY KEY (id);


--
-- Name: source_evidences source_evidences_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.source_evidences
    ADD CONSTRAINT source_evidences_pkey PRIMARY KEY (id);


--
-- Name: subscription_orders subscription_orders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_orders
    ADD CONSTRAINT subscription_orders_pkey PRIMARY KEY (id);


--
-- Name: subscription_properties subscription_properties_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_properties
    ADD CONSTRAINT subscription_properties_pkey PRIMARY KEY (id);


--
-- Name: subscriptions subscriptions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscriptions
    ADD CONSTRAINT subscriptions_pkey PRIMARY KEY (id);


--
-- Name: refresh_tokens uk_18kw8ppjw4gmmgdns9ecyg17b; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT uk_18kw8ppjw4gmmgdns9ecyg17b UNIQUE (jti);


--
-- Name: clan_websites uk_2op60y8otnnlenh587c243t0s; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_websites
    ADD CONSTRAINT uk_2op60y8otnnlenh587c243t0s UNIQUE (clan_id);


--
-- Name: clans uk_4y51xc3q2lauhr9r8l1a8e57u; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clans
    ADD CONSTRAINT uk_4y51xc3q2lauhr9r8l1a8e57u UNIQUE (code);


--
-- Name: users uk_6dotkott2kjsp8vw4d0m25fb7; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uk_6dotkott2kjsp8vw4d0m25fb7 UNIQUE (email);


--
-- Name: access_codes uk_81ow3i75twpftbg2fltnq8eif; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_codes
    ADD CONSTRAINT uk_81ow3i75twpftbg2fltnq8eif UNIQUE (code);


--
-- Name: subscription_orders uk_8p4yxlariyq9ls40picg5i0nc; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_orders
    ADD CONSTRAINT uk_8p4yxlariyq9ls40picg5i0nc UNIQUE (order_code);


--
-- Name: subscriptions uk_9dv0q7il148lff8ryprxo1pxu; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscriptions
    ADD CONSTRAINT uk_9dv0q7il148lff8ryprxo1pxu UNIQUE (code);


--
-- Name: password_reset_tokens uk_ajre85ybxavf1tt4omkrs5p6g; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens
    ADD CONSTRAINT uk_ajre85ybxavf1tt4omkrs5p6g UNIQUE (token_hash);


--
-- Name: clan_committee_memberships uk_clan_committee_memberships_term_member; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_memberships
    ADD CONSTRAINT uk_clan_committee_memberships_term_member UNIQUE (term_id, member_id);


--
-- Name: clan_memberships uk_clan_memberships_user_clan; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_memberships
    ADD CONSTRAINT uk_clan_memberships_user_clan UNIQUE (user_id, clan_id);


--
-- Name: clan_roles uk_clan_roles_clan_code; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_roles
    ADD CONSTRAINT uk_clan_roles_clan_code UNIQUE (clan_id, code);


--
-- Name: member_account_links uk_confirmed_member; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT uk_confirmed_member UNIQUE (confirmed_member_id);


--
-- Name: member_account_links uk_confirmed_user_tree; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT uk_confirmed_user_tree UNIQUE (family_tree_id, confirmed_user_id);


--
-- Name: clan_websites uk_e3tok8jlheqegd31s6j0tearu; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_websites
    ADD CONSTRAINT uk_e3tok8jlheqegd31s6j0tearu UNIQUE (slug);


--
-- Name: change_reviews uk_final_proposal_review; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_reviews
    ADD CONSTRAINT uk_final_proposal_review UNIQUE (final_proposal_id);


--
-- Name: member_names uk_member_name_value; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_names
    ADD CONSTRAINT uk_member_name_value UNIQUE (member_id, name_value, name_type);


--
-- Name: family_members uk_member_tree_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_members
    ADD CONSTRAINT uk_member_tree_id UNIQUE (family_tree_id, id);


--
-- Name: refresh_tokens uk_o2mlirhldriil2y7krapq4frt; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT uk_o2mlirhldriil2y7krapq4frt UNIQUE (token_hash);


--
-- Name: invitations uk_o56bd0xfnd1gi7jtrg6flox2d; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitations
    ADD CONSTRAINT uk_o56bd0xfnd1gi7jtrg6flox2d UNIQUE (invite_code);


--
-- Name: family_relationships uk_relationship_canonical; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_relationships
    ADD CONSTRAINT uk_relationship_canonical UNIQUE (family_tree_id, canonical_key);


--
-- Name: relationship_evidences uk_relationship_evidence; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.relationship_evidences
    ADD CONSTRAINT uk_relationship_evidence UNIQUE (relationship_id, evidence_id);


--
-- Name: restoration_requests uk_rnrmd62e91p7nextl2emmc3fv; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.restoration_requests
    ADD CONSTRAINT uk_rnrmd62e91p7nextl2emmc3fv UNIQUE (restored_media_id);


--
-- Name: sibling_order_assertions uk_sibling_order; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sibling_order_assertions
    ADD CONSTRAINT uk_sibling_order UNIQUE (parent_id, older_member_id, younger_member_id);


--
-- Name: users uk_users_google_subject; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uk_users_google_subject UNIQUE (google_subject);


--
-- Name: users uk_users_verified_phone; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uk_users_verified_phone UNIQUE (verified_phone);


--
-- Name: phone_verification_requests uq_pvr_user_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.phone_verification_requests
    ADD CONSTRAINT uq_pvr_user_id UNIQUE (user_id);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: idx_member_names_search; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_member_names_search ON public.member_names USING btree (member_id, normalized_value);


--
-- Name: idx_member_tree_visibility; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_member_tree_visibility ON public.family_members USING btree (family_tree_id, archived, visibility);


--
-- Name: idx_relationship_tree_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_relationship_tree_status ON public.family_relationships USING btree (family_tree_id, status);


--
-- Name: member_privacy_requests fk147jbm1vdlqay2pyndkltp9vs; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_privacy_requests
    ADD CONSTRAINT fk147jbm1vdlqay2pyndkltp9vs FOREIGN KEY (member_id) REFERENCES public.family_members(id);


--
-- Name: member_account_links fk1kg4xp7v1nd0fh8i7lo6u68c7; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fk1kg4xp7v1nd0fh8i7lo6u68c7 FOREIGN KEY (member_id) REFERENCES public.family_members(id);


--
-- Name: refresh_tokens fk1lih5y2npsf8u5o3vhdb9y0os; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT fk1lih5y2npsf8u5o3vhdb9y0os FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: restoration_requests fk1myql31beyky1aplc1l2x85nj; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.restoration_requests
    ADD CONSTRAINT fk1myql31beyky1aplc1l2x85nj FOREIGN KEY (original_media_id) REFERENCES public.media_assets(id);


--
-- Name: phone_verification_requests fk253ipevcwroocyylgiddmxo2q; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.phone_verification_requests
    ADD CONSTRAINT fk253ipevcwroocyylgiddmxo2q FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: member_merge_records fk2e0w52ectyprycrc89dhjkq49; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_merge_records
    ADD CONSTRAINT fk2e0w52ectyprycrc89dhjkq49 FOREIGN KEY (source_member_id) REFERENCES public.family_members(id);


--
-- Name: duplicate_suggestions fk2x7o54be1950kloo0r94igsy7; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.duplicate_suggestions
    ADD CONSTRAINT fk2x7o54be1950kloo0r94igsy7 FOREIGN KEY (reviewer_id) REFERENCES public.users(id);


--
-- Name: member_account_links fk3aclpdve3tu9pdoh1d9m6rjlw; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fk3aclpdve3tu9pdoh1d9m6rjlw FOREIGN KEY (revoked_by_id) REFERENCES public.users(id);


--
-- Name: clan_websites fk3nnqi3s7vu05d2emhqf97vwdg; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_websites
    ADD CONSTRAINT fk3nnqi3s7vu05d2emhqf97vwdg FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: modification_histories fk3ov8wa0e1ex4roavqb50e3jqe; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modification_histories
    ADD CONSTRAINT fk3ov8wa0e1ex4roavqb50e3jqe FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: family_members fk42yqefv0bw15totp6advmctl; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_members
    ADD CONSTRAINT fk42yqefv0bw15totp6advmctl FOREIGN KEY (merged_into_id) REFERENCES public.family_members(id);


--
-- Name: clan_roles fk44s29jijqemwxe9tag1bgjw6s; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_roles
    ADD CONSTRAINT fk44s29jijqemwxe9tag1bgjw6s FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: source_evidences fk49wrxdx0i1mj0ufptd0e62p0c; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.source_evidences
    ADD CONSTRAINT fk49wrxdx0i1mj0ufptd0e62p0c FOREIGN KEY (provided_by_id) REFERENCES public.users(id);


--
-- Name: change_proposals fk53bpost70mbnecxni1roox1xq; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals
    ADD CONSTRAINT fk53bpost70mbnecxni1roox1xq FOREIGN KEY (other_member_id) REFERENCES public.family_members(id);


--
-- Name: member_account_links fk5bkj7gxkyq7d0o2xcp4xb8j6b; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fk5bkj7gxkyq7d0o2xcp4xb8j6b FOREIGN KEY (confirmed_user_id) REFERENCES public.users(id);


--
-- Name: clan_memberships fk5hgo63x7n9xya6fjbk2ja0f8; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_memberships
    ADD CONSTRAINT fk5hgo63x7n9xya6fjbk2ja0f8 FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: event_media fk5m3mynvwn2n616c34drnphacx; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.event_media
    ADD CONSTRAINT fk5m3mynvwn2n616c34drnphacx FOREIGN KEY (media_asset_id) REFERENCES public.media_assets(id);


--
-- Name: clan_committee_memberships fk5t03raxvfrjlu0bk5mwxp7aot; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_memberships
    ADD CONSTRAINT fk5t03raxvfrjlu0bk5mwxp7aot FOREIGN KEY (term_id) REFERENCES public.clan_committee_terms(id);


--
-- Name: modification_histories fk61aw186w0cg9jkctl1wdwwamb; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modification_histories
    ADD CONSTRAINT fk61aw186w0cg9jkctl1wdwwamb FOREIGN KEY (actor_id) REFERENCES public.users(id);


--
-- Name: restoration_requests fk6hjk3rkxeo5kurcp7c3o8vyy9; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.restoration_requests
    ADD CONSTRAINT fk6hjk3rkxeo5kurcp7c3o8vyy9 FOREIGN KEY (requester_id) REFERENCES public.users(id);


--
-- Name: posts fk6xvn0811tkyo3nfjk2xvqx6ns; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.posts
    ADD CONSTRAINT fk6xvn0811tkyo3nfjk2xvqx6ns FOREIGN KEY (author_id) REFERENCES public.users(id);


--
-- Name: source_evidences fk71ofgta464ajfkys1n6x5i6ov; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.source_evidences
    ADD CONSTRAINT fk71ofgta464ajfkys1n6x5i6ov FOREIGN KEY (family_member_id) REFERENCES public.family_members(id);


--
-- Name: events fk7a9tiyl3gaugxrtjc2m97awui; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.events
    ADD CONSTRAINT fk7a9tiyl3gaugxrtjc2m97awui FOREIGN KEY (location_id) REFERENCES public.locations(id);


--
-- Name: notification_deliveries fk7wuwttjtl6k3gh24n8erl562y; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_deliveries
    ADD CONSTRAINT fk7wuwttjtl6k3gh24n8erl562y FOREIGN KEY (notification_id) REFERENCES public.notifications(id);


--
-- Name: source_evidences fk7ynpnrw7qaw55lwdtm0tiu4ry; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.source_evidences
    ADD CONSTRAINT fk7ynpnrw7qaw55lwdtm0tiu4ry FOREIGN KEY (checked_by_id) REFERENCES public.users(id);


--
-- Name: post_properties fk81rlhus9t2b5fbscbe59dhh0k; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.post_properties
    ADD CONSTRAINT fk81rlhus9t2b5fbscbe59dhh0k FOREIGN KEY (post_id) REFERENCES public.posts(id);


--
-- Name: member_account_links fk86uxe1lw7rfh1f8pmte0gxu04; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fk86uxe1lw7rfh1f8pmte0gxu04 FOREIGN KEY (proposed_by_id) REFERENCES public.users(id);


--
-- Name: invitations fk88f0ea4w8fhwtsy1tkc0sl1xp; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitations
    ADD CONSTRAINT fk88f0ea4w8fhwtsy1tkc0sl1xp FOREIGN KEY (invitee_id) REFERENCES public.users(id);


--
-- Name: family_relationships fk8mytqjv4x4bf8ot2903ggshms; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_relationships
    ADD CONSTRAINT fk8mytqjv4x4bf8ot2903ggshms FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: password_reset_otps fk9c75odu4o05pvbvhn2n9ia0tj; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_otps
    ADD CONSTRAINT fk9c75odu4o05pvbvhn2n9ia0tj FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: member_account_links fk9ryimrtv8vp43qcwwvgtjx16; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fk9ryimrtv8vp43qcwwvgtjx16 FOREIGN KEY (target_user_id) REFERENCES public.users(id);


--
-- Name: locations fk9tfi106ga5908haqcqa7hc96m; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.locations
    ADD CONSTRAINT fk9tfi106ga5908haqcqa7hc96m FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: clan_memberships fk9uqpu0nqqq1j3d6ugphwiaern; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_memberships
    ADD CONSTRAINT fk9uqpu0nqqq1j3d6ugphwiaern FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: notifications fk9y21adhxn0ayjhfocscqox7bh; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT fk9y21adhxn0ayjhfocscqox7bh FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: subscription_orders fka6hllc9mrl5d27426q473kp2q; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_orders
    ADD CONSTRAINT fka6hllc9mrl5d27426q473kp2q FOREIGN KEY (subscription_id) REFERENCES public.subscriptions(id);


--
-- Name: events fkad3qctf7v194mvvepcau9nks5; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.events
    ADD CONSTRAINT fkad3qctf7v194mvvepcau9nks5 FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: duplicate_suggestions fkao853nrrfp71ydlghmbahxhq; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.duplicate_suggestions
    ADD CONSTRAINT fkao853nrrfp71ydlghmbahxhq FOREIGN KEY (duplicate_member_id) REFERENCES public.family_members(id);


--
-- Name: media_albums fkawpmm9ypslbd00lfy5v6xl6qy; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_albums
    ADD CONSTRAINT fkawpmm9ypslbd00lfy5v6xl6qy FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: family_relationships fkbf0dwjbotxi1lkcfu6vwfqxwx; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_relationships
    ADD CONSTRAINT fkbf0dwjbotxi1lkcfu6vwfqxwx FOREIGN KEY (to_member_id) REFERENCES public.family_members(id);


--
-- Name: clan_memberships fkc2e7emkqfs9m2qduktt3cslqv; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_memberships
    ADD CONSTRAINT fkc2e7emkqfs9m2qduktt3cslqv FOREIGN KEY (role_id) REFERENCES public.clan_roles(id);


--
-- Name: invitations fkc93ihvftpd11j547qgc9fobmc; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitations
    ADD CONSTRAINT fkc93ihvftpd11j547qgc9fobmc FOREIGN KEY (inviter_id) REFERENCES public.users(id);


--
-- Name: media_assets fkcbfslxu9h03rs5v3rg0l4a0ho; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_assets
    ADD CONSTRAINT fkcbfslxu9h03rs5v3rg0l4a0ho FOREIGN KEY (uploader_id) REFERENCES public.users(id);


--
-- Name: family_member_media fkcco9iwcqs22w2gjy2tyr601lm; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_member_media
    ADD CONSTRAINT fkcco9iwcqs22w2gjy2tyr601lm FOREIGN KEY (family_member_id) REFERENCES public.family_members(id);


--
-- Name: reports fkd3qiw2om5d2oh5xb7fbdcq225; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reports
    ADD CONSTRAINT fkd3qiw2om5d2oh5xb7fbdcq225 FOREIGN KEY (reporter_id) REFERENCES public.users(id);


--
-- Name: member_privacy_requests fkdk45fk1ern29cetkh5kdeeu6; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_privacy_requests
    ADD CONSTRAINT fkdk45fk1ern29cetkh5kdeeu6 FOREIGN KEY (reviewer_id) REFERENCES public.users(id);


--
-- Name: events fkdocju8m76a3f8o6ljh2jrn2ra; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.events
    ADD CONSTRAINT fkdocju8m76a3f8o6ljh2jrn2ra FOREIGN KEY (organizer_id) REFERENCES public.users(id);


--
-- Name: subscription_properties fke36xxdxmt1k6vu59sscd80gyv; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_properties
    ADD CONSTRAINT fke36xxdxmt1k6vu59sscd80gyv FOREIGN KEY (subscription_id) REFERENCES public.subscriptions(id);


--
-- Name: notification_rules fkelftp4x6uecyry3nbjg8wv3rn; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_rules
    ADD CONSTRAINT fkelftp4x6uecyry3nbjg8wv3rn FOREIGN KEY (event_id) REFERENCES public.events(id);


--
-- Name: email_verification_otps fkesbi756wm002lbh9cptn5id02; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.email_verification_otps
    ADD CONSTRAINT fkesbi756wm002lbh9cptn5id02 FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: member_merge_records fkeuiv7j8ndv1wqktw5nm9r0o3; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_merge_records
    ADD CONSTRAINT fkeuiv7j8ndv1wqktw5nm9r0o3 FOREIGN KEY (target_member_id) REFERENCES public.family_members(id);


--
-- Name: member_account_links fkf06aup4dpvwqsla310lwdj2oj; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fkf06aup4dpvwqsla310lwdj2oj FOREIGN KEY (confirmed_member_id) REFERENCES public.family_members(id);


--
-- Name: audit_logs fkf2uqqjmo7gvd8fq7ac81fgc0m; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit_logs
    ADD CONSTRAINT fkf2uqqjmo7gvd8fq7ac81fgc0m FOREIGN KEY (actor_id) REFERENCES public.users(id);


--
-- Name: donations fkfmuc0iur9gdu3nnlxjmslbito; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.donations
    ADD CONSTRAINT fkfmuc0iur9gdu3nnlxjmslbito FOREIGN KEY (event_id) REFERENCES public.events(id);


--
-- Name: access_codes fkfsfeaco2s5lppia4o4bu40x9b; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_codes
    ADD CONSTRAINT fkfsfeaco2s5lppia4o4bu40x9b FOREIGN KEY (website_id) REFERENCES public.clan_websites(id);


--
-- Name: access_logs fkg5hsjqn8c6r2lieprhno3yp2m; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_logs
    ADD CONSTRAINT fkg5hsjqn8c6r2lieprhno3yp2m FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: member_merge_records fkgcg2as67srwd47cxqxm8e13fs; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_merge_records
    ADD CONSTRAINT fkgcg2as67srwd47cxqxm8e13fs FOREIGN KEY (actor_id) REFERENCES public.users(id);


--
-- Name: sibling_order_assertions fkgempgrfie5pb91uuybw24ln3j; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sibling_order_assertions
    ADD CONSTRAINT fkgempgrfie5pb91uuybw24ln3j FOREIGN KEY (younger_member_id) REFERENCES public.family_members(id);


--
-- Name: invitations fkgmd1er4vo95w4spcvg047pcu8; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitations
    ADD CONSTRAINT fkgmd1er4vo95w4spcvg047pcu8 FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: event_media fkh1op3uneorrw24lyv4eya6mg3; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.event_media
    ADD CONSTRAINT fkh1op3uneorrw24lyv4eya6mg3 FOREIGN KEY (event_id) REFERENCES public.events(id);


--
-- Name: member_names fkh3sagugxfol9fkvrmt8ruk67y; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_names
    ADD CONSTRAINT fkh3sagugxfol9fkvrmt8ruk67y FOREIGN KEY (member_id) REFERENCES public.family_members(id);


--
-- Name: relationship_evidences fkhsyjynhlgrp08te4uc7a89265; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.relationship_evidences
    ADD CONSTRAINT fkhsyjynhlgrp08te4uc7a89265 FOREIGN KEY (evidence_id) REFERENCES public.source_evidences(id);


--
-- Name: member_merge_records fkhtt52pxb84idd7cg63frqkkb; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_merge_records
    ADD CONSTRAINT fkhtt52pxb84idd7cg63frqkkb FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: duplicate_suggestions fkijfct6vprugaol5l875vd8rvw; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.duplicate_suggestions
    ADD CONSTRAINT fkijfct6vprugaol5l875vd8rvw FOREIGN KEY (source_member_id) REFERENCES public.family_members(id);


--
-- Name: clan_committee_memberships fkiw9lh726w5kppdmsrj880if50; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_memberships
    ADD CONSTRAINT fkiw9lh726w5kppdmsrj880if50 FOREIGN KEY (member_id) REFERENCES public.users(id);


--
-- Name: clan_committee_terms fkixrgwogbnncspon8g807gte1l; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clan_committee_terms
    ADD CONSTRAINT fkixrgwogbnncspon8g807gte1l FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: media_assets fkj98evq8k3h4haa5go92avhhxd; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_assets
    ADD CONSTRAINT fkj98evq8k3h4haa5go92avhhxd FOREIGN KEY (album_id) REFERENCES public.media_albums(id);


--
-- Name: member_account_links fkjuw4yjtfmva7asgj2lko7esv2; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_account_links
    ADD CONSTRAINT fkjuw4yjtfmva7asgj2lko7esv2 FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: password_reset_tokens fkk3ndxg5xp6v7wd4gjyusp15gq; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.password_reset_tokens
    ADD CONSTRAINT fkk3ndxg5xp6v7wd4gjyusp15gq FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: change_proposals fkkkwy0htsr4a0xn8x3609yeam4; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals
    ADD CONSTRAINT fkkkwy0htsr4a0xn8x3609yeam4 FOREIGN KEY (subject_member_id) REFERENCES public.family_members(id);


--
-- Name: posts fkl8rl88fiuifuuj7hk3us881qn; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.posts
    ADD CONSTRAINT fkl8rl88fiuifuuj7hk3us881qn FOREIGN KEY (website_id) REFERENCES public.clan_websites(id);


--
-- Name: family_members fklecqabvt6rnlfrme5oxbrtsoq; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_members
    ADD CONSTRAINT fklecqabvt6rnlfrme5oxbrtsoq FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: change_reviews fklpkye4akpsnvxwimxhdy8bv4i; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_reviews
    ADD CONSTRAINT fklpkye4akpsnvxwimxhdy8bv4i FOREIGN KEY (reviewer_id) REFERENCES public.users(id);


--
-- Name: family_members fkmdci0l8jglw0mya47m16lnutn; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_members
    ADD CONSTRAINT fkmdci0l8jglw0mya47m16lnutn FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: donations fkmhh0q3cacdim80fftadg4j5lh; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.donations
    ADD CONSTRAINT fkmhh0q3cacdim80fftadg4j5lh FOREIGN KEY (clan_id) REFERENCES public.clans(id);


--
-- Name: change_proposals fkmhna08e4mvg7kg4kmpk577a4t; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals
    ADD CONSTRAINT fkmhna08e4mvg7kg4kmpk577a4t FOREIGN KEY (target_relationship_id) REFERENCES public.family_relationships(id);


--
-- Name: family_member_media fkmn84yxr00wcuyd0u87d0xk2nj; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_member_media
    ADD CONSTRAINT fkmn84yxr00wcuyd0u87d0xk2nj FOREIGN KEY (media_asset_id) REFERENCES public.media_assets(id);


--
-- Name: change_reviews fkmqp69s27kbk86olg3vxerwdrs; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_reviews
    ADD CONSTRAINT fkmqp69s27kbk86olg3vxerwdrs FOREIGN KEY (proposal_id) REFERENCES public.change_proposals(id);


--
-- Name: subscription_orders fkmxki36mbd1dxsmmtgebvft97d; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.subscription_orders
    ADD CONSTRAINT fkmxki36mbd1dxsmmtgebvft97d FOREIGN KEY (buyer_id) REFERENCES public.users(id);


--
-- Name: change_proposals fkn3o7j9l42jfs3uey5fq3bywuc; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals
    ADD CONSTRAINT fkn3o7j9l42jfs3uey5fq3bywuc FOREIGN KEY (proposer_id) REFERENCES public.users(id);


--
-- Name: sibling_order_assertions fkn7y494kjsbd1a9bh7wna7ptyx; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sibling_order_assertions
    ADD CONSTRAINT fkn7y494kjsbd1a9bh7wna7ptyx FOREIGN KEY (parent_id) REFERENCES public.family_members(id);


--
-- Name: member_privacy_requests fkn83jxbk65ddvf57pn3jub086g; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_privacy_requests
    ADD CONSTRAINT fkn83jxbk65ddvf57pn3jub086g FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: relationship_evidences fko36n9nrm46t93h95agaex6l6i; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.relationship_evidences
    ADD CONSTRAINT fko36n9nrm46t93h95agaex6l6i FOREIGN KEY (relationship_id) REFERENCES public.family_relationships(id);


--
-- Name: access_logs fkos82k5wydg068wl3h7ng7gv99; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_logs
    ADD CONSTRAINT fkos82k5wydg068wl3h7ng7gv99 FOREIGN KEY (access_code_id) REFERENCES public.access_codes(id);


--
-- Name: donations fkp8lwp38vg4a0v2y69d2krn562; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.donations
    ADD CONSTRAINT fkp8lwp38vg4a0v2y69d2krn562 FOREIGN KEY (donor_id) REFERENCES public.users(id);


--
-- Name: security_logs fkpmcopat4pk11quwpjt71nvit7; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.security_logs
    ADD CONSTRAINT fkpmcopat4pk11quwpjt71nvit7 FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: clans fkqf4hl6hdtqce6p2mh402xckps; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.clans
    ADD CONSTRAINT fkqf4hl6hdtqce6p2mh402xckps FOREIGN KEY (owner_id) REFERENCES public.users(id);


--
-- Name: events fkqye09padgt22526voatnsbppu; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.events
    ADD CONSTRAINT fkqye09padgt22526voatnsbppu FOREIGN KEY (related_member_id) REFERENCES public.family_members(id);


--
-- Name: sibling_order_assertions fkrpf5gr04on9e7ks2r0so8drre; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sibling_order_assertions
    ADD CONSTRAINT fkrpf5gr04on9e7ks2r0so8drre FOREIGN KEY (older_member_id) REFERENCES public.family_members(id);


--
-- Name: change_proposals fkrq0dv6qqhxk67hedkem5uoxlf; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.change_proposals
    ADD CONSTRAINT fkrq0dv6qqhxk67hedkem5uoxlf FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);


--
-- Name: family_relationships fks5271opu0qvugkp89ovx0uyb9; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_relationships
    ADD CONSTRAINT fks5271opu0qvugkp89ovx0uyb9 FOREIGN KEY (from_member_id) REFERENCES public.family_members(id);


--
-- Name: member_privacy_requests fkse054labncph0a7mi4ood85tm; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.member_privacy_requests
    ADD CONSTRAINT fkse054labncph0a7mi4ood85tm FOREIGN KEY (requester_id) REFERENCES public.users(id);


--
-- Name: restoration_requests fkswi0e0mg6p1e0fp3r2lg4ktkx; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.restoration_requests
    ADD CONSTRAINT fkswi0e0mg6p1e0fp3r2lg4ktkx FOREIGN KEY (restored_media_id) REFERENCES public.media_assets(id);


--
-- Name: notification_preferences fkt9qjvmcl36i14utm5uptyqg84; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_preferences
    ADD CONSTRAINT fkt9qjvmcl36i14utm5uptyqg84 FOREIGN KEY (user_id) REFERENCES public.users(id);


--
-- Name: family_trees fkvor6o7p8i73l8w8itlrim13u; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.family_trees
    ADD CONSTRAINT fkvor6o7p8i73l8w8itlrim13u FOREIGN KEY (clan_id) REFERENCES public.clans(id);

ALTER TABLE ONLY public.family_tree_kinship_terms
    ADD CONSTRAINT fk_family_tree_kinship_terms_tree FOREIGN KEY (tree_id) REFERENCES public.family_trees(id);


--
-- PostgreSQL database dump complete
--


-- Additional PostgreSQL guards; application tree locks still enforce ancestry/order cycles.
ALTER TABLE public.family_relationships ADD CONSTRAINT fk_relationship_from_tree FOREIGN KEY (family_tree_id,from_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.family_relationships ADD CONSTRAINT fk_relationship_to_tree FOREIGN KEY (family_tree_id,to_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.family_members ADD CONSTRAINT fk_member_merge_tree FOREIGN KEY (family_tree_id,merged_into_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_account_links ADD CONSTRAINT fk_account_link_member_tree FOREIGN KEY (family_tree_id,member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_account_links ADD CONSTRAINT ck_account_confirmation CHECK ((status='CONFIRMED' AND confirmed_user_id=target_user_id AND confirmed_member_id=member_id AND confirmed_user_id IS NOT NULL AND confirmed_member_id IS NOT NULL) OR (status<>'CONFIRMED' AND confirmed_user_id IS NULL AND confirmed_member_id IS NULL));
ALTER TABLE public.member_privacy_requests ADD CONSTRAINT fk_privacy_member_tree FOREIGN KEY (family_tree_id,member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_merge_records ADD CONSTRAINT fk_merge_source_tree FOREIGN KEY (family_tree_id,source_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_merge_records ADD CONSTRAINT fk_merge_target_tree FOREIGN KEY (family_tree_id,target_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.change_proposals ADD CONSTRAINT fk_proposal_subject_tree FOREIGN KEY (family_tree_id,subject_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.change_proposals ADD CONSTRAINT fk_proposal_other_tree FOREIGN KEY (family_tree_id,other_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.change_reviews ADD CONSTRAINT ck_final_review_subject CHECK (final_proposal_id IS NULL OR final_proposal_id=proposal_id);
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_relationship CHECK (status<>'ACCEPTED' OR (family_tree_id IS NOT NULL AND canonical_key IS NOT NULL AND source_note IS NOT NULL AND length(btrim(source_note))>0 AND relationship_type NOT IN ('ADOPTIVE_PARENT','ADOPTIVE_CHILD','SIBLING','GRANDPARENT_GRANDCHILD')));
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_parent_fields CHECK (status<>'ACCEPTED' OR relationship_type<>'PARENT_CHILD' OR (parentage_kind IS NOT NULL AND parent_role IS NOT NULL AND (parentage_kind='BIOLOGICAL' OR episode IS NOT NULL)));
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_symmetric_pair CHECK (status<>'ACCEPTED' OR relationship_type NOT IN ('SPOUSE','PARTNER','SIBLING_ASSERTION') OR from_member_id<to_member_id);
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_episode CHECK (status<>'ACCEPTED' OR relationship_type NOT IN ('SPOUSE','PARTNER') OR episode IS NOT NULL);
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_canonical_inactive CHECK (status='ACCEPTED' OR canonical_key IS NULL);
CREATE UNIQUE INDEX uk_accepted_biological_parent ON public.family_relationships(family_tree_id,to_member_id,parent_role) WHERE status='ACCEPTED' AND relationship_type='PARENT_CHILD' AND parentage_kind='BIOLOGICAL' AND parent_role IN ('FATHER','MOTHER');
CREATE UNIQUE INDEX uk_accepted_biological_pair ON public.family_relationships(family_tree_id,from_member_id,to_member_id) WHERE status='ACCEPTED' AND relationship_type='PARENT_CHILD' AND parentage_kind='BIOLOGICAL';
-- FK checks for deleting/merging referenced IDs otherwise scan all profiles for every row (observed in 50k fixture cleanup).
CREATE INDEX idx_member_merged_into ON public.family_members(merged_into_id) WHERE merged_into_id IS NOT NULL;

-- EVENT-02B: durable IN_APP jobs; no dependent data is cascade-deleted.
CREATE TABLE public.event_reminder_jobs (
    id bigint GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    rule_id bigint NOT NULL,
    recipient_id bigint NOT NULL,
    notification_id bigint,
    event_version bigint NOT NULL,
    rule_version bigint NOT NULL,
    due_at timestamp(6) with time zone NOT NULL,
    available_at timestamp(6) with time zone NOT NULL,
    status character varying(32) NOT NULL,
    attempts integer NOT NULL,
    claim_token character varying(36),
    lease_until timestamp(6) with time zone,
    CONSTRAINT uk_event_reminder_rule_recipient UNIQUE (rule_id, recipient_id),
    CONSTRAINT uk_event_reminder_notification UNIQUE (notification_id),
    CONSTRAINT fk_event_reminder_rule FOREIGN KEY (rule_id) REFERENCES public.notification_rules(id),
    CONSTRAINT fk_event_reminder_recipient FOREIGN KEY (recipient_id) REFERENCES public.users(id),
    CONSTRAINT fk_event_reminder_notification FOREIGN KEY (notification_id) REFERENCES public.notifications(id),
    CONSTRAINT ck_event_reminder_state CHECK (
        status IN ('PENDING','CLAIMED','SENT','CANCELLED','FAILED') AND attempts BETWEEN 0 AND 3
        AND event_version >= 0 AND rule_version >= 0
        AND available_at >= due_at AND (status NOT IN ('CLAIMED','SENT') OR attempts >= 1)
        AND ((status='CLAIMED' AND claim_token IS NOT NULL AND lease_until IS NOT NULL)
            OR (status<>'CLAIMED' AND claim_token IS NULL AND lease_until IS NULL))
        AND ((status='SENT' AND notification_id IS NOT NULL) OR (status<>'SENT' AND notification_id IS NULL)))
);
CREATE INDEX idx_event_reminder_claim ON public.event_reminder_jobs(status, available_at, lease_until, id);
-- Event private-media tickets. This baseline is for new databases only.
CREATE TABLE public.event_media_uploads (
    id bigint GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    created_at timestamp without time zone,
    updated_at timestamp without time zone,
    event_id bigint NOT NULL,
    uploader_id bigint NOT NULL,
    asset_id bigint,
    event_version bigint NOT NULL,
    source_member_id bigint,
    source_key varchar(255) NOT NULL,
    sealed_key varchar(255),
    content_type varchar(255) NOT NULL,
    file_size bigint NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    status varchar(32) NOT NULL,
    claim_token varchar(36),
    lease_until timestamp with time zone,
    CONSTRAINT uk_event_media_upload_source UNIQUE (source_key),
    CONSTRAINT uk_event_media_upload_sealed UNIQUE (sealed_key),
    CONSTRAINT uk_event_media_upload_asset UNIQUE (asset_id),
    CONSTRAINT ck_event_media_upload CHECK (
        event_version >= 0 AND file_size BETWEEN 1 AND 20971520
        AND content_type IN ('image/jpeg','image/png','image/webp','image/gif')
        AND ((status='PENDING' AND claim_token IS NULL AND lease_until IS NULL AND sealed_key IS NULL AND asset_id IS NULL)
          OR (status='VERIFYING' AND claim_token IS NOT NULL AND lease_until IS NOT NULL AND sealed_key IS NOT NULL AND asset_id IS NULL)
          OR (status='VERIFIED' AND claim_token IS NULL AND lease_until IS NULL AND sealed_key IS NOT NULL AND asset_id IS NOT NULL)))
);

ALTER TABLE public.event_media_uploads
    ADD CONSTRAINT fk_event_media_upload_event FOREIGN KEY (event_id) REFERENCES public.events(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_event_media_upload_user FOREIGN KEY (uploader_id) REFERENCES public.users(id),
    ADD CONSTRAINT fk_event_media_upload_asset FOREIGN KEY (asset_id) REFERENCES public.media_assets(id);
ALTER TABLE public.event_media ADD CONSTRAINT uk_event_media_pair UNIQUE (event_id, media_asset_id);
