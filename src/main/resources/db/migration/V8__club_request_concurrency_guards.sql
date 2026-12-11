-- Concurrency and uniqueness guards for US-11 club creation proposals.
-- Prevents concurrent submissions or approvals from creating duplicate pending proposals,
-- duplicate active clubs, or linking two proposals to the same created club.

create unique index if not exists uq_pending_club_request_name
    on club_creation_requests (lower(trim(name)))
    where status = 'PENDING';

create unique index if not exists uq_active_club_name
    on clubs (lower(trim(name)))
    where archived = false;

create unique index if not exists uq_club_request_created_club
    on club_creation_requests (created_club_id)
    where created_club_id is not null;
