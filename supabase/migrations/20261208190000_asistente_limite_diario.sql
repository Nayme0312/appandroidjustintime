-- Límite diario de mensajes del asistente (Edge Function gemini-assistant).
--
-- - Cada usuario (uid de Firebase) tiene su propio contador por día.
-- - El día cambia a medianoche, hora del Pacífico (America/Los_Angeles, con horario de verano).
-- - Solo la Edge Function (rol service_role) puede usar estas tablas y funciones.
--   La app Android nunca las toca: anon y authenticated no tienen ningún permiso
--   y RLS está activado sin políticas.
-- - Los registros de más de 30 días se borran solos al consumir mensajes.

-- ───────────────────────────── Tablas ─────────────────────────────

-- Contador de mensajes por usuario y día.
-- devoluciones: mensajes devueltos ese día por fallos de Gemini (con tope, para que las
-- devoluciones no permitan saltarse el límite).
create table public.asistente_uso_diario (
  uid          text        not null check (char_length(uid) between 1 and 128),
  dia          date        not null,
  mensajes     integer     not null default 0 check (mensajes >= 0),
  devoluciones integer     not null default 0 check (devoluciones >= 0),
  actualizado  timestamptz not null default now(),
  primary key (uid, dia)
);

comment on table public.asistente_uso_diario is
  'Mensajes del asistente usados por usuario (uid de Firebase) y día (hora del Pacífico). Solo service_role.';

create index asistente_uso_diario_dia_idx on public.asistente_uso_diario (dia);

-- Un registro por mensaje consumido: permite devolver cada mensaje UNA sola vez.
create table public.asistente_consumos (
  id          uuid        primary key default gen_random_uuid(),
  uid         text        not null check (char_length(uid) between 1 and 128),
  dia         date        not null,
  creado      timestamptz not null default now(),
  devuelto_en timestamptz
);

comment on table public.asistente_consumos is
  'Cada mensaje consumido del asistente; devuelto_en marca si se devolvió (una sola vez). Solo service_role.';

create index asistente_consumos_dia_idx on public.asistente_consumos (dia);

-- ───────────────────────────── Seguridad ─────────────────────────────

alter table public.asistente_uso_diario enable row level security;
alter table public.asistente_consumos  enable row level security;
-- Sin políticas: con RLS activado, anon y authenticated no ven ni modifican ninguna fila.
-- Además se retiran los permisos que Supabase concede por defecto en el esquema public.
revoke all on table public.asistente_uso_diario from public, anon, authenticated;
revoke all on table public.asistente_consumos  from public, anon, authenticated;
grant select, insert, update, delete on table public.asistente_uso_diario to service_role;
grant select, insert, update, delete on table public.asistente_consumos  to service_role;

-- ───────────────────────────── Consumir ─────────────────────────────

-- Intenta consumir 1 mensaje del día actual para p_uid.
-- Atómico: el incremento es una única sentencia INSERT ... ON CONFLICT DO UPDATE ... WHERE
-- mensajes < p_limite. Con peticiones simultáneas, Postgres bloquea la fila del contador y
-- evalúa la condición con el valor ya actualizado, así que nunca se supera p_limite.
-- Devuelve: permitido, usados (tras consumir), restantes y consumo_id (para devolverlo).
create function public.asistente_consumir_mensaje(p_uid text, p_limite integer)
returns table (permitido boolean, usados integer, restantes integer, consumo_id uuid)
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_dia      date := (now() at time zone 'America/Los_Angeles')::date;
  v_usados   integer;
  v_consumo  uuid;
begin
  if p_uid is null or char_length(p_uid) not between 1 and 128 then
    raise exception 'uid no válido' using errcode = '22023';
  end if;
  if p_limite is null or p_limite not between 1 and 1000 then
    raise exception 'límite no válido' using errcode = '22023';
  end if;

  -- Limpieza: registros de más de 30 días (usa los índices por día).
  delete from public.asistente_uso_diario where dia < v_dia - 30;
  delete from public.asistente_consumos  where dia < v_dia - 30;

  insert into public.asistente_uso_diario as u (uid, dia, mensajes)
  values (p_uid, v_dia, 1)
  on conflict (uid, dia) do update
    set mensajes = u.mensajes + 1, actualizado = now()
    where u.mensajes < p_limite
  returning u.mensajes into v_usados;

  if v_usados is null then
    -- Ya estaba en el límite: no se consume nada.
    select u.mensajes into v_usados
    from public.asistente_uso_diario u
    where u.uid = p_uid and u.dia = v_dia;
    return query select false, coalesce(v_usados, p_limite), 0, null::uuid;
    return;
  end if;

  insert into public.asistente_consumos (uid, dia)
  values (p_uid, v_dia)
  returning id into v_consumo;

  return query select true, v_usados, greatest(p_limite - v_usados, 0), v_consumo;
end;
$$;

-- ───────────────────────────── Devolver ─────────────────────────────

-- Devuelve el mensaje del consumo p_consumo_id (si Gemini falló).
-- - Cada consumo se devuelve como mucho UNA vez: su fila se bloquea (FOR UPDATE) y solo
--   se acepta si aún no estaba devuelto.
-- - Como mucho p_max_devoluciones devoluciones por usuario y día: el tope se comprueba en la
--   misma sentencia atómica que resta el mensaje (UPDATE ... WHERE devoluciones < tope), así
--   que ni con peticiones simultáneas se supera. Con el tope alcanzado el mensaje queda
--   contado: en el peor caso un usuario llega a 30 + p_max_devoluciones llamadas a Gemini.
-- Devuelve true solo si devolvió el mensaje; false si ya estaba devuelto, si es de otro
-- usuario, si no existe o si se alcanzó el tope.
create function public.asistente_devolver_mensaje(
  p_uid text,
  p_consumo_id uuid,
  p_max_devoluciones integer
)
returns boolean
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_dia date;
begin
  if p_max_devoluciones is null or p_max_devoluciones not between 0 and 100 then
    raise exception 'tope de devoluciones no válido' using errcode = '22023';
  end if;

  select c.dia into v_dia
  from public.asistente_consumos c
  where c.id = p_consumo_id
    and c.uid = p_uid
    and c.devuelto_en is null
  for update;

  if v_dia is null then
    return false;
  end if;

  update public.asistente_uso_diario u
     set mensajes = u.mensajes - 1,
         devoluciones = u.devoluciones + 1,
         actualizado = now()
   where u.uid = p_uid
     and u.dia = v_dia
     and u.mensajes > 0
     and u.devoluciones < p_max_devoluciones;

  if not found then
    return false;
  end if;

  update public.asistente_consumos c
     set devuelto_en = now()
   where c.id = p_consumo_id;

  return true;
end;
$$;

-- Solo la Edge Function (service_role) puede ejecutarlas.
revoke all on function public.asistente_consumir_mensaje(text, integer) from public, anon, authenticated;
revoke all on function public.asistente_devolver_mensaje(text, uuid, integer) from public, anon, authenticated;
grant execute on function public.asistente_consumir_mensaje(text, integer) to service_role;
grant execute on function public.asistente_devolver_mensaje(text, uuid, integer) to service_role;
