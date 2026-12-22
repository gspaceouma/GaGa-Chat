-- Production performance cleanup: avoid per-row auth.uid() evaluation in
-- wallet RLS policies and remove only byte-for-byte duplicate non-constraint
-- indexes confirmed by pg_indexes on the production project.

ALTER POLICY virtual_cards_select_own ON public.virtual_cards
  USING (user_id = (SELECT auth.uid()));

ALTER POLICY wallet_topup_intents_select_own ON public.wallet_topup_intents
  USING (user_id = (SELECT auth.uid()));

ALTER POLICY wallet_tx_select_own ON public.wallet_transactions
  USING (user_id = (SELECT auth.uid()));

DROP INDEX IF EXISTS public.idx_blocked_users_blocked;
DROP INDEX IF EXISTS public.idx_blocked_users_blocker;
DROP INDEX IF EXISTS public.idx_security_events_user;
DROP INDEX IF EXISTS public.wallet_topup_intents_user_idx;
DROP INDEX IF EXISTS public.idx_wallet_transactions_related_user_id;
DROP INDEX IF EXISTS public.wallet_transactions_created_at_idx;
