-- =============================================================================
-- Migration 001: Initial schema for Multi-Tenant City Complaint System
--
-- This script creates:
--   1. Required PostgreSQL extensions (PostGIS, pgvector, uuid-ossp)
--   2. Application database role with limited privileges
--   3. Core tables: tenants, complaints, complaint_groups, complaint_group_members
--   4. Row-Level Security (RLS) policies for tenant isolation
--   5. Indexes: composite for RLS performance, GiST for geo, HNSW for vectors
--
-- Run once against a fresh database. Safe to re-run (IF NOT EXISTS guards).
-- =============================================================================


-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 1: Extensions
-- ─────────────────────────────────────────────────────────────────────────────

CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";


-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 2: Application Role
-- ─────────────────────────────────────────────────────────────────────────────

DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'appuser') THEN
        CREATE ROLE appuser WITH LOGIN PASSWORD 'apppassword';
    END IF;
END$$;

GRANT USAGE ON SCHEMA public TO appuser;

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO appuser;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO appuser;

GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO appuser;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO appuser;


-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 3: Tables
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE IF NOT EXISTS tenants (
    id            UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    city          VARCHAR(100) NOT NULL,
    department    VARCHAR(100) NOT NULL,
    webhook_url   TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT tenants_city_dept_unique UNIQUE (city, department)
);

CREATE TABLE IF NOT EXISTS complaint_groups (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    city_id             UUID        NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    department_id       UUID        NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    category            VARCHAR(50) NOT NULL,
    representative_id   UUID,
    complaint_count     INT         NOT NULL DEFAULT 1,
    centroid            GEOMETRY(Point, 4326),
    status              VARCHAR(20) NOT NULL DEFAULT 'open',
    first_reported_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_reported_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS complaints (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    city_id         UUID        NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    department_id   UUID        NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    category        VARCHAR(50) NOT NULL,
    title           TEXT,
    description     TEXT        NOT NULL,
    location        GEOMETRY(Point, 4326) NOT NULL,
    h3_cell         BIGINT      NOT NULL,
    address         TEXT,
    photo_urls      TEXT[],
    group_id        UUID        REFERENCES complaint_groups(id) ON DELETE SET NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'open',
    embedding       VECTOR(384) NOT NULL,
    submitter_email TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE complaint_groups
    ADD CONSTRAINT fk_representative
    FOREIGN KEY (representative_id) REFERENCES complaints(id) ON DELETE SET NULL;

CREATE TABLE IF NOT EXISTS complaint_group_members (
    complaint_id        UUID    NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    group_id            UUID    NOT NULL REFERENCES complaint_groups(id) ON DELETE CASCADE,
    similarity_score    FLOAT   NOT NULL,
    added_at            TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (complaint_id, group_id)
);


-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 4: Row-Level Security (RLS)
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE complaints              ENABLE ROW LEVEL SECURITY;
ALTER TABLE complaint_groups        ENABLE ROW LEVEL SECURITY;
ALTER TABLE complaint_group_members ENABLE ROW LEVEL SECURITY;

-- ── Complaints RLS ────────────────────────────────────────────────────────────
CREATE POLICY complaints_tenant_isolation_select ON complaints
    FOR SELECT TO appuser
    USING (
        city_id::text       = current_setting('app.city_id',       true)
        AND department_id::text = current_setting('app.department_id', true)
    );

CREATE POLICY complaints_tenant_isolation_insert ON complaints
    FOR INSERT TO appuser
    WITH CHECK (
        city_id::text       = current_setting('app.city_id',       true)
        AND department_id::text = current_setting('app.department_id', true)
    );

CREATE POLICY complaints_tenant_isolation_update ON complaints
    FOR UPDATE TO appuser
    USING (
        city_id::text       = current_setting('app.city_id',       true)
        AND department_id::text = current_setting('app.department_id', true)
    );

-- ── Complaint Groups RLS ──────────────────────────────────────────────────────
CREATE POLICY groups_tenant_isolation_select ON complaint_groups
    FOR SELECT TO appuser
    USING (
        city_id::text       = current_setting('app.city_id',       true)
        AND department_id::text = current_setting('app.department_id', true)
    );

CREATE POLICY groups_tenant_isolation_insert ON complaint_groups
    FOR INSERT TO appuser
    WITH CHECK (
        city_id::text       = current_setting('app.city_id',       true)
        AND department_id::text = current_setting('app.department_id', true)
    );

CREATE POLICY groups_tenant_isolation_update ON complaint_groups
    FOR UPDATE TO appuser
    USING (
        city_id::text       = current_setting('app.city_id',       true)
        AND department_id::text = current_setting('app.department_id', true)
    );

-- ── Group Members RLS ─────────────────────────────────────────────────────────
CREATE POLICY members_tenant_isolation_select ON complaint_group_members
    FOR SELECT TO appuser
    USING (
        EXISTS (
            SELECT 1 FROM complaints c
            WHERE c.id = complaint_id
              AND c.city_id::text       = current_setting('app.city_id',       true)
              AND c.department_id::text = current_setting('app.department_id', true)
        )
    );

CREATE POLICY members_tenant_isolation_insert ON complaint_group_members
    FOR INSERT TO appuser
    WITH CHECK (
        EXISTS (
            SELECT 1 FROM complaints c
            WHERE c.id = complaint_id
              AND c.city_id::text       = current_setting('app.city_id',       true)
              AND c.department_id::text = current_setting('app.department_id', true)
        )
    );


-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 5: Indexes
-- ─────────────────────────────────────────────────────────────────────────────

CREATE INDEX IF NOT EXISTS idx_complaints_tenant_created
    ON complaints (city_id, department_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_complaints_geo
    ON complaints USING GIST (location);

CREATE INDEX IF NOT EXISTS idx_complaints_h3_cell
    ON complaints (city_id, department_id, category, h3_cell);

CREATE INDEX IF NOT EXISTS idx_complaints_embedding
    ON complaints USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

CREATE INDEX IF NOT EXISTS idx_complaints_open_status
    ON complaints (status, created_at)
    WHERE status = 'open';

CREATE INDEX IF NOT EXISTS idx_groups_tenant_category
    ON complaint_groups (city_id, department_id, category, status);

-- ── Updated_at trigger ────────────────────────────────────────────────────────
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS complaints_updated_at ON complaints;
CREATE TRIGGER complaints_updated_at
    BEFORE UPDATE ON complaints
    FOR EACH ROW
    EXECUTE FUNCTION update_updated_at_column();
