-- ============================================================================
-- Require a live authenticated session in legacy client-callable RPCs.
--
-- The session guard is already used by newer messaging, group, call and wallet
-- RPCs. These older overloads still checked auth.uid() only, which lets a
-- revoked session continue using them until its JWT expires.
--
-- Preserve each existing function body and privileges; inject the same guard
-- at function entry. Abort rather than silently skipping a signature or
-- rewriting a function whose body shape is unexpected.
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
      ('public.create_topup_intent(numeric,text,text,text)'),
      ('public.wallet_convert(numeric,text,text)'),
      ('public.wallet_spend_coins(numeric,text)'),
      ('public.wallet_transfer(text,numeric,text,text,text)')
    ) as target(signature)
  loop
    v_definition := pg_get_functiondef(v_target.function_signature);

    if position('gaga_private.session_active' in lower(v_definition)) > 0 then
      continue;
    end if;

    v_updated := regexp_replace(
      v_definition,
      '(?i)(AS \$function\$[[:space:]]*\nBEGIN[[:space:]]*\n)',
      E'\\1  IF NOT gaga_private.session_active() THEN\n    RAISE EXCEPTION ''Active session required'' USING ERRCODE = ''42501'';\n  END IF;\n',
      'g'
    );

    if v_updated = v_definition
       or position('gaga_private.session_active' in lower(v_updated)) = 0 then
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
    'public.create_topup_intent(numeric,text,text,text)'::regprocedure,
    'public.wallet_convert(numeric,text,text)'::regprocedure,
    'public.wallet_spend_coins(numeric,text)'::regprocedure,
    'public.wallet_transfer(text,numeric,text,text,text)'::regprocedure
  ]
  loop
    if position('gaga_private.session_active' in lower(pg_get_functiondef(v_signature))) = 0 then
      raise exception 'Active-session guard missing from %', v_signature;
    end if;
  end loop;
end;
$verify$;
