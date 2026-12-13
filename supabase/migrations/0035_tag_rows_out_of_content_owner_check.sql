-- A policy that reads its own table recurses, so the insert policies of 0034 ask these instead.
create function public.has_tag_row(row_id uuid, owner uuid) returns boolean
language sql stable security definer set search_path = '' as $$
    select exists (select 1 from public.tag where id = row_id and user_id = owner);
$$;

create function public.has_machine_tag_row(row_id uuid, owner uuid) returns boolean
language sql stable security definer set search_path = '' as $$
    select exists (select 1 from public.machine_tag where id = row_id and user_id = owner);
$$;

drop policy tag_insert_own_guarded_or_coached on public.tag;
create policy tag_insert_own_guarded_or_coached on public.tag
    for insert with check (
        ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
        and (
            id = public.tag_content_id(user_id::text || '/' || name)
            or (deleted and public.has_tag_row(id, user_id))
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
            or (deleted and public.has_machine_tag_row(id, user_id))
        )
    );
