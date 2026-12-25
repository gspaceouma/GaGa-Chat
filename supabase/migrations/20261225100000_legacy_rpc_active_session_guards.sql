-- ============================================================================
-- Require a live authenticated session in legacy client-callable RPCs.
-- Preserve existing function logic, signatures, and privileges.
-- ============================================================================

do $migration$
declare
  v_target record;
  v_definition text;
  v_updated text;
  v_language text;
begin
  for v_target in
    select target.signature::regprocedure as function_signature
    from (values
      ('public.clear_chat(text)'),
      ('public.get_my_profile()'),
      ('public.virtual_card_enabled()'),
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

    select l.lanname into v_language
      from pg_proc p join pg_language l on l.oid = p.prolang
     where p.oid = v_target.function_signature::oid;

    if v_language = 'sql' then
      if v_target.function_signature = 'public.get_my_profile()'::regprocedure then
        -- Preserve the profile projection and own-row filter.
        v_updated := regexp_replace(
          v_definition,
          '(?i)WHERE u\\.id = auth\\.uid\\(\\);',
          'WHERE u.id = auth.uid() AND gaga_private.session_active();',
          'g'
        );
      elsif v_target.function_signature = 'public.virtual_card_enabled()'::regprocedure then
        -- Keep trusted server-role reads available; user JWTs require a live session.
        v_updated := regexp_replace(
          v_definition,
          '(?i)WHERE flag = ''virtual_card''',
          'WHERE flag = ''virtual_card'' AND (auth.role() = ''service_role'' OR gaga_private.session_active())',
          'g'
        );
      else
        raise exception 'No SQL guard transformation defined for %', v_target.function_signature;
      end if;
    else
      -- PL/pgSQL: insert after BEGIN, including functions with DECLARE blocks.
      v_updated := regexp_replace(
        v_definition,
        '(?i)\r?\nbegin\r?\n',
        E'\nbegin\n  IF NOT gaga_private.session_active() THEN\n    RAISE EXCEPTION ''Active session required'' USING ERRCODE = ''42501'';\n  END IF;\n',
        'g'
      );
    end if;

    if v_updated = v_definition
       or strpos(lower(v_updated), 'gaga_private.session_active') = 0 then
      raise exception 'Could not safely add active-session guard to %',
        v_target.function_signature;
    end if;

    execute v_updated;
  end loop;
end;
$migration$;

do $verify$
declare
  v_signature regprocedure;
begin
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
    if strpos(lower(pg_get_functiondef(v_signature)), 'gaga_private.session_active') = 0 then
      raise exception 'Active-session guard missing from %', v_signature;
    end if;
  end loop;
end;
$verify$;
