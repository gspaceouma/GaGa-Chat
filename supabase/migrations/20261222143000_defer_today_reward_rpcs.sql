-- Today/daily-challenge rewards are explicitly deferred from the
-- communications-first Play Store launch. Keep the functions for a later
-- reintroduction, but prevent client RPC execution until that feature returns.
revoke execute on function public.claim_challenge_coins(uuid, integer) from public, anon, authenticated;
revoke execute on function public.claim_challenge_coins(uuid, uuid) from public, anon, authenticated;
revoke execute on function public.claim_daily_challenge(text) from public, anon, authenticated;
