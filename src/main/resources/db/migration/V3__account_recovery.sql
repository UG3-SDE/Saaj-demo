alter table accounts add column credential_version bigint not null default 0;

create table password_recovery (
    user_id bigint primary key references accounts on delete cascade,
    token_digest char(64) not null unique,
    expires_at timestamptz not null
);
