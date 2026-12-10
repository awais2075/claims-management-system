-- Team performance also counts approvals refused because they were over the person's limit
-- (journal #65). This was first edited into V7, which had already been applied to a local
-- database, so Flyway refused to start; V7 is back as applied and the change lives here.
ALTER TABLE team_activity DROP CONSTRAINT team_activity_activity_check;
ALTER TABLE team_activity ADD CONSTRAINT team_activity_activity_check
    CHECK (activity IN ('STARTED', 'HANDED_OFF', 'APPROVED', 'REJECTED', 'REFUSED_OVER_LIMIT'));
