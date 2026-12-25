create table login_account (
  phone varchar(15) primary key,
  code_until timestamp with time zone
);
create table business (
  id uuid primary key,
  owner_phone varchar(15) not null unique references login_account(phone),
  name varchar(100) not null,
  integration_key uuid not null unique,
  mock_mode varchar(10) default 'ok' not null
);
create table room (
  id uuid primary key,
  business_id uuid not null references business(id),
  name varchar(100) not null,
  weekdays varchar(20) not null,
  opens time not null,
  closes time not null,
  hourly_rate numeric(12,2) not null check (hourly_rate > 0),
  check (opens < closes),
  unique (business_id, id)
);
create table tariff (
  room_id uuid not null references room(id),
  weekday integer not null check (weekday between 1 and 7),
  starts time not null,
  ends time not null,
  min_minutes integer not null check (min_minutes >= 1),
  hourly_rate numeric(12,2) not null check (hourly_rate > 0),
  check (starts < ends),
  primary key(room_id, weekday, starts, min_minutes)
);
create table rental_booking (
  id uuid primary key,
  business_id uuid not null,
  room_id uuid not null,
  client_phone varchar(15) not null,
  starts timestamp not null,
  ends timestamp not null,
  amount numeric(14,2) not null check (amount >= 0),
  status varchar(12) not null check (status in ('BOOKED','CONFIRMED','CANCELLED')),
  revision integer not null default 1,
  cancelled_at timestamp with time zone,
  cancelled_by varchar(15),
  check (starts < ends),
  check ((status='CANCELLED' and cancelled_at is not null and cancelled_by is not null)
      or (status<>'CANCELLED' and cancelled_at is null and cancelled_by is null)),
  foreign key (business_id, room_id) references room(business_id, id)
);
create index booking_calendar on rental_booking(room_id, starts, ends);
create index booking_client on rental_booking(client_phone, starts);
create table command_result (
  actor varchar(55) not null,
  request_key uuid not null,
  command_text text not null,
  response_text text not null,
  primary key(actor, request_key)
);
create table delivery (
  id uuid primary key,
  business_id uuid not null references business(id),
  booking_id uuid not null references rental_booking(id),
  revision integer not null,
  event_type varchar(30) not null,
  payload text not null,
  status varchar(10) default 'PENDING' not null,
  attempts integer default 0 not null,
  next_at timestamp with time zone default current_timestamp not null,
  lease uuid,
  last_error varchar(400),
  unique (booking_id, revision)
);
create index delivery_pending on delivery(status, next_at);
create table mock_receipt (
  id uuid not null,
  business_id uuid not null references business(id),
  event_type varchar(30) not null,
  received_at timestamp with time zone default current_timestamp not null,
  primary key(business_id,id)
);
