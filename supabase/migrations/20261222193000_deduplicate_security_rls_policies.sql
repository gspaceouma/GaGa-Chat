-- Remove redundant permissive RLS policies without changing effective access.
-- security_events already has authenticated-only owner policies plus the
-- restrictive active-session policy. The PUBLIC policies duplicated those
-- predicates and did not grant anonymous access because auth.uid() is NULL.
drop policy if exists security_events_insert_own on public.security_events;
drop policy if exists security_events_select_own on public.security_events;

-- user_settings already has user_settings_rw (ALL) scoped to auth.uid(),
-- plus restrictive active-session and private-row guards. The four
-- gaga_user_settings_* policies duplicate that access path.
drop policy if exists gaga_user_settings_delete on public.user_settings;
drop policy if exists gaga_user_settings_insert on public.user_settings;
drop policy if exists gaga_user_settings_select on public.user_settings;
drop policy if exists gaga_user_settings_update on public.user_settings;
