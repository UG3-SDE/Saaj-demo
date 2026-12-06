create index announcements_club_recent
    on announcements (club_id, created_at desc, announcement_id desc);
