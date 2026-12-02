-- EdgeMesh Local Development Seed Data (Migration 002)
-- Idempotent seed matching the exact bundled mobile Logistics v1.0.0 INT8 artifact.

-- Default organization matching mobile AppPreferencesSnapshot.DEFAULT_ORG_ID
INSERT INTO organizations (id, slug, name)
VALUES ('org-edgemesh-ind', 'edgemesh-ind', 'EdgeMesh India Dev Workspace')
ON CONFLICT (id) DO NOTHING;

-- Default local development admin user (password: edgemesh-dev-admin, bcrypt hashed via pgcrypto)
-- Local dev only: never reuse this credential in production deployments.
INSERT INTO users (org_id, email, password_hash, role)
VALUES (
    'org-edgemesh-ind',
    'admin@edgemesh.local',
    crypt('edgemesh-dev-admin', gen_salt('bf', 10)),
    'ORG_ADMIN'
)
ON CONFLICT (email) DO NOTHING;

-- Seed the 3 v1.0.0 INT8 model manifests.
-- logistics-v1.0.0-int8 matches the exact SHA-256 and byte size bundled in /mobile/shared assets.
INSERT INTO model_versions (
    id,
    org_id,
    domain_pack,
    semver,
    quantization_type,
    file_size_bytes,
    sha256_hash,
    download_url,
    canary_cohort_percent,
    status,
    benchmark_map_score
)
VALUES
    (
        'logistics-v1.0.0-int8',
        'org-edgemesh-ind',
        'LOGISTICS',
        'v1.0.0',
        'INT8',
        4563519,
        '2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b',
        'http://localhost:9000/edgemesh-models/logistics-v1.0.0-int8.tflite',
        100,
        'ACTIVE',
        0.831
    ),
    (
        'safety-v1.0.0-int8',
        'org-edgemesh-ind',
        'SAFETY',
        'v1.0.0',
        'INT8',
        4563519,
        '2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b',
        'http://localhost:9000/edgemesh-models/safety-v1.0.0-int8.tflite',
        25,
        'STAGING',
        NULL
    ),
    (
        'facility-v1.0.0-int8',
        'org-edgemesh-ind',
        'FACILITY',
        'v1.0.0',
        'INT8',
        4563519,
        '2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b',
        'http://localhost:9000/edgemesh-models/facility-v1.0.0-int8.tflite',
        10,
        'STAGING',
        NULL
    )
ON CONFLICT (id) DO NOTHING;
