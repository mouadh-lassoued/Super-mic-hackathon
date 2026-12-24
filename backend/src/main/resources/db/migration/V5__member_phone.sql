-- Members gain a required phone number.
-- NOT VALID: every new or updated row must have a non-blank phone, while members registered
-- before this migration keep NULL until an admin fills it in (no placeholder data is invented).
ALTER TABLE team_members ADD COLUMN phone VARCHAR(30);
ALTER TABLE team_members
    ADD CONSTRAINT chk_team_members_phone_required
    CHECK (phone IS NOT NULL AND btrim(phone) <> '') NOT VALID;
