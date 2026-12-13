-- A row whose id no longer follows its content must still be deletable, or a device's delete of it
-- waits in the outbox for ever. A deleted row is never read as a tag, and it comes back to life
-- only through the full check.
drop policy tag_update_own_guarded_or_coached on public.tag;
create policy tag_update_own_guarded_or_coached on public.tag
    for update
    using ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
    with check (
        ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
        and (deleted or id = public.tag_content_id(user_id::text || '/' || name))
    );

drop policy machine_tag_update_own_guarded_or_coached on public.machine_tag;
create policy machine_tag_update_own_guarded_or_coached on public.machine_tag
    for update
    using ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
    with check (
        ((select auth.uid()) = user_id or public.guards(user_id) or public.coaches(user_id))
        and (
            deleted
            or (
                exists (select 1 from public.machine m
                        where m.id = machine_id and m.user_id = machine_tag.user_id)
                and exists (select 1 from public.tag t
                            where t.id = tag_id and t.user_id = machine_tag.user_id
                              and machine_tag.id
                                  = public.tag_content_id(machine_id::text || '/' || t.name))
            )
        )
    );

-- Tags renamed in place keep the id of their old name. Each live machine they tag moves to the
-- tag of the new name, unless it already has a link to that tag: a deleted one is the owner's.
create temporary table broken_tag as
select id, user_id, name from public.tag
where id <> public.tag_content_id(user_id::text || '/' || name);

insert into public.tag (id, user_id, name, updated_at, deleted)
select public.tag_content_id(user_id::text || '/' || name), user_id, name, now(), false
from broken_tag
on conflict (id) do nothing;

insert into public.machine_tag (id, user_id, machine_id, tag_id, updated_at, deleted)
select distinct public.tag_content_id(mt.machine_id::text || '/' || b.name), mt.user_id,
       mt.machine_id, public.tag_content_id(b.user_id::text || '/' || b.name), now(), false
from public.machine_tag mt
join broken_tag b on b.id = mt.tag_id
join public.machine m on m.id = mt.machine_id and not m.deleted
where not mt.deleted
on conflict (id) do nothing;

update public.machine_tag set deleted = true, updated_at = now()
where tag_id in (select id from broken_tag) and not deleted;

update public.tag set deleted = true, updated_at = now()
where id in (select id from broken_tag) and not deleted;

drop table broken_tag;
