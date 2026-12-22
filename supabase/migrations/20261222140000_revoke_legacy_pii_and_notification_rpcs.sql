-- Reapply the privacy and notification RPC revocations after the
-- broad SECURITY DEFINER grant reconciliation. These functions are not
-- required by the Android client: phone sign-in must be verified through
-- Supabase Auth, and notification creation is server-owned.
revoke execute on function public.lookup_phone_login(text) from public, anon, authenticated;
revoke execute on function public.create_notification(uuid, text, text, text, uuid, jsonb) from public, anon, authenticated;
