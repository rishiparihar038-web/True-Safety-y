-- True Safety Hardened Supabase SQL Setup
-- Supabase Dashboard -> SQL Editor में सिर्फ यही पूरा SQL रन करें।

create table if not exists public.numbers (
  phone text primary key,
  display_name text not null,
  carrier text default '',
  category text default 'unknown',
  spam_signals integer not null default 0,
  risk_score integer not null default 0 check (risk_score between 0 and 100),
  verified boolean not null default false,
  is_unlisted boolean not null default false,
  updated_at timestamptz not null default now()
);

create table if not exists public.name_suggestions (
  id bigserial primary key,
  phone text not null references public.numbers(phone) on delete cascade,
  suggested_name text not null,
  votes integer not null default 1,
  unique (phone, suggested_name)
);

create table if not exists public.spam_reports (
  id bigserial primary key,
  phone text not null references public.numbers(phone) on delete cascade,
  category text not null,
  note text default '',
  created_at timestamptz not null default now()
);

create index if not exists idx_numbers_risk on public.numbers(risk_score desc);
create index if not exists idx_reports_phone on public.spam_reports(phone);

-- Drop old void functions so PostgreSQL allows jsonb return type upgrade
drop function if exists public.submit_name_suggestion(text, text);
drop function if exists public.report_spam_number(text, text, text);
drop function if exists public.lookup_caller(text);

-- Hardened: submit_name_suggestion (search_path + input validation)
create or replace function public.submit_name_suggestion(p_phone text, p_name text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_phone text := trim(coalesce(p_phone, ''));
  v_name  text := trim(coalesce(p_name, ''));
begin
  if v_phone !~ '^\+[0-9]{7,15}$' then
    return jsonb_build_object('ok', false, 'error', 'Invalid phone format (use E.164 like +9198XXXXXXXX)');
  end if;

  if length(v_name) < 2 or length(v_name) > 80 then
    return jsonb_build_object('ok', false, 'error', 'Name must be between 2 and 80 characters');
  end if;

  insert into public.numbers (phone, display_name)
  values (v_phone, v_name)
  on conflict (phone) do nothing;

  insert into public.name_suggestions (phone, suggested_name, votes)
  values (v_phone, v_name, 1)
  on conflict (phone, suggested_name)
  do update set votes = public.name_suggestions.votes + 1;

  update public.numbers n
  set display_name = (
    select s.suggested_name
    from public.name_suggestions s
    where s.phone = v_phone
    order by s.votes desc, s.id asc
    limit 1
  ),
  updated_at = now()
  where n.phone = v_phone
    and n.verified = false
    and n.is_unlisted = false;

  return jsonb_build_object('ok', true, 'phone', v_phone);
end;
$$;

-- Hardened: report_spam_number (search_path + input validation)
create or replace function public.report_spam_number(
  p_phone text,
  p_category text,
  p_note text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_phone    text := trim(coalesce(p_phone, ''));
  v_category text := left(trim(coalesce(p_category, 'scam')), 40);
  v_note     text := left(trim(coalesce(p_note, '')), 300);
begin
  if v_phone !~ '^\+[0-9]{7,15}$' then
    return jsonb_build_object('ok', false, 'error', 'Invalid phone format (use E.164 like +9198XXXXXXXX)');
  end if;

  if v_category = '' then
    v_category := 'scam';
  end if;

  insert into public.numbers (phone, display_name, category, spam_signals, risk_score)
  values (v_phone, 'Suspected Spam', 'scam', 1, 65)
  on conflict (phone) do update
  set spam_signals = public.numbers.spam_signals + 1,
      category = 'scam',
      risk_score = least(100, greatest(public.numbers.risk_score, 65) + 5),
      updated_at = now();

  insert into public.spam_reports (phone, category, note)
  values (v_phone, v_category, v_note);

  return jsonb_build_object('ok', true, 'phone', v_phone);
end;
$$;

-- Safe read-only lookup
create or replace function public.lookup_caller(p_phone text)
returns table (
  phone text,
  display_name text,
  carrier text,
  category text,
  spam_signals integer,
  risk_score integer,
  verified boolean
)
language sql
stable
security definer
set search_path = public
as $$
  select phone, display_name, carrier, category, spam_signals, risk_score, verified
  from public.numbers
  where phone = trim(coalesce(p_phone, ''))
    and is_unlisted = false
  limit 1;
$$;

alter table public.numbers enable row level security;
alter table public.name_suggestions enable row level security;
alter table public.spam_reports enable row level security;

revoke all on function public.lookup_caller(text) from public;
revoke all on function public.submit_name_suggestion(text, text) from public;
revoke all on function public.report_spam_number(text, text, text) from public;

grant execute on function public.lookup_caller(text) to anon, authenticated;
grant execute on function public.submit_name_suggestion(text, text) to anon, authenticated;
grant execute on function public.report_spam_number(text, text, text) to anon, authenticated;
