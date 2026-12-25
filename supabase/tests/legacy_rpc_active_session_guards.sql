-- Read-only catalogue regression for the legacy RPC active-session migration.
-- This suite runs after local migrations on a disposable Supabase database.
do $test$
declare
  v_signature regprocedure;
  v_definition text;
begin
  if to_regprocedure('gaga_private.session_active()') is null then
    raise exception 'gaga_private.session_active() is missing';
  end if;

  foreach v_signature in array array[
    'public.clear_chat(text)'::regprocedure,
    'public.get_my_profile()'::regprocedure,
    'public.virtual_card_enabled()'::regprocedure,
    'public.create_topup_intent(numeric,text,text,text)'::regprocedure,
    'public.wallet_convert(numeric,text,text)'::regprocedure,
    'public.wallet_spend_coins(numeric,text)'::regprocedure,
    'public.wallet_transfer(text,numeric,text,text,text)'::regprocedure,
    'public.wallet_transfer(uuid,uuid,numeric,text,text)'::regprocedure
  ]
  loop
    v_definition := pg_get_functiondef(v_signature);
    if position('gaga_private.session_active' in lower(v_definition)) = 0 then
      raise exception 'Active-session guard missing from %', v_signature;
    end if;
  end loop;
end;
$test$;
