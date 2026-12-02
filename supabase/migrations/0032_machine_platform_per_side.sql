-- True when a per-side weight has the platform weight on each side; null until the owner
-- answers.
alter table public.machine add column platform_per_side boolean;
