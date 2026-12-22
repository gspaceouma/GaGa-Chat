-- The legacy text/numeric challenge-claim overload trusts a caller-supplied
-- reward amount and predates the server-authoritative UUID overload. The Today
-- feature is deferred from the initial release, so disable this unsafe RPC
-- rather than leave a client-callable arbitrary coin-credit path.
REVOKE EXECUTE ON FUNCTION public.claim_challenge_coins(text, numeric)
  FROM PUBLIC, anon, authenticated, service_role;
