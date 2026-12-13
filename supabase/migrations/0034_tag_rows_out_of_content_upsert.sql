-- A push is an upsert, and Postgres checks the insert policy on it even when the row exists. So a
-- device's delete of a row whose id no longer follows its content passes here too, but only for a
-- row its owner already has: a new id still follows its content, or a friend could take it.
drop policy tag_insert_own_guarded_or_coached on public.tag;
create policy tag_insert_own_guarded_or_coached on public.tag
    for insert with check (
        ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
        and (
            id = public.tag_content_id(user_id::text || '/' || name)
            or (deleted and exists (select 1 from public.tag own
                                    where own.id = tag.id and own.user_id = tag.user_id))
        )
    );

drop policy machine_tag_insert_own_guarded_or_coached on public.machine_tag;
create policy machine_tag_insert_own_guarded_or_coached on public.machine_tag
    for insert with check (
        ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
        and (
            (
                exists (select 1 from public.machine m
                        where m.id = machine_id and m.user_id = machine_tag.user_id)
                and exists (select 1 from public.tag t
                            where t.id = tag_id and t.user_id = machine_tag.user_id
                              and machine_tag.id
                                  = public.tag_content_id(machine_id::text || '/' || t.name))
            )
            or (deleted and exists (select 1 from public.machine_tag own
                                    where own.id = machine_tag.id
                                      and own.user_id = machine_tag.user_id))
        )
    );
