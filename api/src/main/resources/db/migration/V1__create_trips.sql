create table trip (
    id         uuid         primary key,
    owner_id   varchar(255) not null,
    name       varchar(120) not null,
    currency   varchar(4)   not null,
    version    bigint       not null,
    created_at timestamptz  not null,
    updated_at timestamptz  not null
);

create index trip_owner_updated_idx on trip (owner_id, updated_at desc);

create table expense (
    id            uuid          primary key,
    trip_id       uuid          not null references trip (id) on delete cascade,
    position      integer       not null,
    description   varchar(200)  not null,
    paid_by       varchar(100)  not null,
    amount_cents  bigint        not null check (amount_cents >= 0),
    split_between varchar(2000) not null
);

create index expense_trip_idx on expense (trip_id, position);
