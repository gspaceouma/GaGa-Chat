-- Remove implicit anon execution from public SECURITY DEFINER functions.
-- Preserve authenticated RPC access for non-trigger functions; internal trigger
-- functions remain callable only by their owner. Future postgres-created
-- functions in public must explicitly grant the roles they need.
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
  REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;

DO $$
DECLARE
  f record;
  fn text;
BEGIN
  FOR f IN
    SELECT p.oid,
           EXISTS (
             SELECT 1 FROM pg_trigger t
             WHERE t.tgfoid = p.oid AND NOT t.tgisinternal
           ) AS is_trigger
      FROM pg_proc p
      JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public'
       AND p.prosecdef
  LOOP
    fn := f.oid::regprocedure::text;
    EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM PUBLIC, anon', fn);
    IF f.is_trigger THEN
      EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM authenticated, service_role', fn);
    ELSE
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated, service_role', fn);
    END IF;
  END LOOP;
END
$$;

-- Legacy phone-to-email lookup leaks account identifiers and is not used by
-- the Android client. Supabase Auth OTP is the supported phone-login flow.
REVOKE EXECUTE ON FUNCTION public.lookup_phone_login(text)
  FROM PUBLIC, anon, authenticated, service_role;
