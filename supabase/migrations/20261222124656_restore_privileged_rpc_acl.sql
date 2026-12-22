-- Restore least-privilege RPC grants after the broad authenticated grant in
-- 20261222082318. Preserve only trusted server access for internal helpers.
DO $$
DECLARE
  sig text;
  service_only text[] := ARRAY[
    'public._gaga_anon_key()',
    'public.check_message_rate_limit(uuid)',
    'public.cleanup_disappearing_messages()',
    'public.cleanup_phase4_housekeeping()',
    'public.cleanup_stale_typing()',
    'public.deliver_scheduled_messages()',
    'public.claim_idempotency_key(text,text,text)',
    'public.complete_idempotency_key(text,jsonb)',
    'public.cache_link_preview(text,text,text,text,text)',
    'public.chat_has_blocked_pair(text)',
    'public.is_blocked(uuid,uuid)',
    'public.admin_award_coins(text,numeric,text,text)',
    'public.admin_award_coins(uuid,numeric,text,text)',
    'public.credit_wallet_from_settlement(uuid,text)',
    'public.expire_play_integrity_challenges(interval,integer)',
    'public.expire_stale_topup_intents(interval,integer)',
    'public.gaga_cleanup_expired_messages()',
    'public.gaga_expired_media_queue_batch(integer)',
    'public.gaga_mark_expired_media_deleted(uuid[])',
    'public.gaga_record_expired_media_failure(uuid[],text)',
    'public.gaga_view_once_garbage()',
    'public.gaga_regional_push_allowed(uuid,text)'
  ];
  disabled text[] := ARRAY[
    'public.send_call_push(text,text,boolean,text,text,text,bigint)',
    'public.send_call_cancel_push(text)'
  ];
BEGIN
  FOREACH sig IN ARRAY service_only LOOP
    IF to_regprocedure(sig) IS NOT NULL THEN
      EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM PUBLIC, anon, authenticated', sig);
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO service_role', sig);
    END IF;
  END LOOP;

  FOREACH sig IN ARRAY disabled LOOP
    IF to_regprocedure(sig) IS NOT NULL THEN
      EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM PUBLIC, anon, authenticated, service_role', sig);
    END IF;
  END LOOP;

  -- Trigger functions are invoked by PostgreSQL triggers, not app RPC calls.
  FOREACH sig IN ARRAY ARRAY[
    'public.notify_new_message()',
    'public.handle_new_profile()'
  ] LOOP
    IF to_regprocedure(sig) IS NOT NULL THEN
      EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM PUBLIC, anon, authenticated, service_role', sig);
    END IF;
  END LOOP;
END
$$;
