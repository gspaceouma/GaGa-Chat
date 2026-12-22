-- Restrict SECURITY DEFINER wallet metadata helpers to trusted server roles.
-- These helpers are only consumed internally by SECURITY DEFINER wallet RPCs;
-- authenticated clients must not call them directly to inspect feature flags
-- or configured transaction limits.
REVOKE ALL ON FUNCTION public.wallet_flag_enabled(text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.wallet_flag_enabled(text) TO service_role;

REVOKE ALL ON FUNCTION public.wallet_limit(text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.wallet_limit(text) TO service_role;
