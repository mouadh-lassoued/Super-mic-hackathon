-- Admin account seed — Super Mario Hackathon (5 organizers, equal permissions).
-- Apply manually (see docs/runbooks/admin-provisioning.md). NOT a Flyway migration.
-- Passwords were generated randomly and shared out-of-band by the project owner;
-- only BCrypt hashes ($2a$, cost 10) are stored here. Idempotent: existing emails are skipped.

INSERT INTO admins (email, password_hash, display_name, is_active)
VALUES
    ('fadizarai122@gmail.com', '$2a$10$n3zKRdsOmANRnCLsEE8X6OIQTyeSbVN4gjtddwDwOBG0O5kA18gAa', 'Fedi', TRUE),
    ('medaminejd1@gmail.com', '$2a$10$JxC6QXCfQJXe4JclLn.9BuBpbL4C8HwLZmcPX90IoWPCohVDsW8Lu', 'Amine', TRUE),
    ('melkiayoub724@gmail.com', '$2a$10$EGwr0Wudow7NgagJKSq3mOlSXjyOudqId.sbX3eemhltlsTdtB0CG', 'Ayoub', TRUE),
    ('mlassoued14@gmail.com', '$2a$10$UGS6Tpg3zWAK43OECbgH7OdEOA7xrNZOJ9sv8F5riDasRASuN6OD2', 'Mouadh', TRUE),
    ('louayrougui101@gmail.com', '$2a$10$P.QgDh2WdMbK1/LaIOmP0OlUONXZhIvYLeKFk6zd43HyrOIkAoCA.', 'Louay', TRUE)
ON CONFLICT (lower(email)) DO NOTHING;
