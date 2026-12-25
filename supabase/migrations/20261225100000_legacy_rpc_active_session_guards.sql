-- ============================================================================
-- Require a live authenticated session in legacy client-callable RPCs.
--
-- Preserve each existing function body and privileges. Insert the guard at
-- the PL/pgSQL executable BEGIN, after any DECLARE section. The regex accepts
-- both LF and CRLF source returned by pg_get_functiondef.
-- ============================================================================

do $migration$
declare
  v_target record;
  v_definition text;
  v_updated text;
begin
  for v_target in
    select target.signature::regprocedure as function_signature
    from (values
      ('public.clear_chat(text)'),
      ('public.get_my_profile()'),
      ('public.create_topup_intent(numeric,text,text,text)'),
      ('public.wallet_convert(numeric,text,text)'),
      ('public.wallet_spend_coins(numeric,text)'),
      ('public.wallet_transfer(text,numeric,text,text,text)'),
      ('public.wallet_transfer(uuid,uuid,numeric,text,text)')
    ) as target(signature)
  loop
    v_definition := pg_get_functiondef(v_target.function_signature);

    if strpos(lower(v_definition), 'gaga_private.session_active') > 0 then
      continue;
    end if;

    v_updated := regexp_replace(
      v_definition,
      '(?i)\r?\nbegin\r?\n',
      E'\nbegin\n  IF NOT gaga_private.session_active() THEN\n    RAISE EXCEPTION ''Active session required'' USING ERRCODE = ''42501'';\n  END IF;\n',
      'g'
    );

    if v_updated = v_definition
       or strpos(lower(v_updated), 'gaga_private.session_active') = 0 then
      raise exception 'Could not safely add active-session guard to %',
        v_target.function_signature;
    end if;

    execute v_updated;
  end loop;
end;
$migration$;

-- Postcondition: every targeted client-callable RPC now checks the live session.
do $verify$
declare
  v_signature regprocedure;
begin
  foreach v_signature in array array[
    'public.clear_chat(text)'::regprocedure,
    'public.get_my_profile()'::regprocedure,
    'public.create_topup_intent(numeric,text,text,text)'::regprocedure,
    'public.wallet_convert(numeric,text,text)'::regprocedure,
    'public.wallet_spend_coins(numeric,text)'::regprocedure,
    'public.wallet_transfer(text,numeric,text,text,text)'::regprocedure,
    'public.wallet_transfer(uuid,uuid,numeric,text,text)'::regprocedure
  ]
  loop
    if strpos(lower(pg_get_functiondef(v_signature)), 'gaga_private.session_active') = 0 then
      raise exception 'Active-session guard missing from %', v_signature;
    end if;
  end loop;
end;
$verify$;
