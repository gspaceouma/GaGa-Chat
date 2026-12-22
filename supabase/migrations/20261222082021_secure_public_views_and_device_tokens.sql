-- Prevent the three exposed compatibility views from bypassing base-table RLS.
-- Keep device tokens private to the owning authenticated user.
BEGIN;

ALTER VIEW public.device_tokens SET (security_invoker = true);
ALTER VIEW public.per_chat_preferences SET (security_invoker = true);
ALTER VIEW public.public_profiles SET (security_invoker = true);

-- The previous permissive session-only policies ORed with the ownership policy,
-- allowing any active authenticated session to read every device row.
DROP POLICY IF EXISTS gaga_active_session ON public.user_devices;
DROP POLICY IF EXISTS user_devices_rw ON public.user_devices;
DROP POLICY IF EXISTS user_devices_session ON public.user_devices;
DROP POLICY IF EXISTS user_devices_own ON public.user_devices;

CREATE POLICY user_devices_own
ON public.user_devices
FOR ALL
TO authenticated
USING (
  user_id = (SELECT auth.uid())
  AND (SELECT gaga_private.session_active())
)
WITH CHECK (
  user_id = (SELECT auth.uid())
  AND (SELECT gaga_private.session_active())
);

-- per_chat_preferences is a compatibility view over this table. Grant only
-- SELECT to authenticated clients and enforce ownership at the base table.
GRANT SELECT ON public.chat_user_settings TO authenticated;
DROP POLICY IF EXISTS chat_user_settings_self_select ON public.chat_user_settings;
CREATE POLICY chat_user_settings_self_select
ON public.chat_user_settings
FOR SELECT
TO authenticated
USING (
  user_id = (SELECT auth.uid())
  AND (SELECT gaga_private.session_active())
);

COMMIT;
