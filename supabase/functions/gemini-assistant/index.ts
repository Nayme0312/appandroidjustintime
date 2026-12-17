// Edge Function: gemini-assistant
// Recibe { "message": "..." } por POST, lo envía a Google Gemini y
// devuelve { "reply": "..." }.
//
// Acceso en dos capas, ambas obligatorias:
//   1. Clave publishable de Supabase (cabecera "apikey"), comprobada por withSupabase.
//   2. Firebase ID token del usuario (cabecera "x-firebase-id-token"), verificado aquí
//      según https://firebase.google.com/docs/auth/admin/verify-id-tokens
//      (firma RS256, kid, exp, iat, aud, iss, sub y auth_time).
// Sin un token válido se responde 401 y nunca se llama a Gemini.
//
// Límite: 30 mensajes por usuario y día (medianoche, hora del Pacífico), contados en
// Postgres de forma atómica antes de llamar a Gemini. Si algo falla (500/502/503/504 o
// timeout) el mensaje se devuelve, una sola vez y como mucho 5 veces por usuario y día.

// Setup type definitions for built-in Supabase Runtime APIs
import "@supabase/functions-js/edge-runtime.d.ts";
import { withSupabase } from "@supabase/server";
// jose 6.3.0 (deno.json): la misma versión que ya usa @supabase/server internamente.
import { decodeProtectedHeader, errors as joseErrors, importX509, jwtVerify } from "jose";

// ── Firebase Authentication ──
// ID del proyecto de Firebase de la app (no es un secreto: también va dentro del APK).
const FIREBASE_PROJECT_ID = "just-in-time-8ec0e";
const FIREBASE_ISSUER = `https://securetoken.google.com/${FIREBASE_PROJECT_ID}`;
// Claves públicas oficiales con las que Google firma los ID tokens de Firebase.
const FIREBASE_CERTS_URL =
  "https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com";
const FIREBASE_TOKEN_HEADER = "x-firebase-id-token";
const CERTS_TIMEOUT_MS = 5_000;
// Si Google no indica max-age, las claves se guardan en memoria este tiempo.
const CERTS_DEFAULT_TTL_MS = 60 * 60 * 1000;
// Un kid desconocido solo provoca una nueva descarga de claves cada este tiempo
// (rotación de claves sin permitir forzar descargas con tokens inventados).
const CERTS_MIN_REFETCH_MS = 60_000;
// Margen por diferencia de reloj entre servidores (s).
const CLOCK_TOLERANCE_S = 30;
const MAX_TOKEN_LENGTH = 4096;
const MAX_UID_LENGTH = 128;

// Modelo único (estable en la lista oficial de la Gemini API).
const GEMINI_MODEL = "gemini-3.5-flash-lite";
const GEMINI_URL =
  `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`;

// Límite de espera de la llamada a Gemini (ms), muy por debajo del
// límite de tiempo de las Edge Functions.
const GEMINI_TIMEOUT_MS = 30_000;
// Tope de longitud de la respuesta (tokens). La instrucción de sistema ya pide respuestas breves.
// Evita respuestas tan largas que agoten el tiempo de espera.
const GEMINI_MAX_OUTPUT_TOKENS = 2048;

// Instrucción de sistema: la app lee las respuestas en voz alta (TextToSpeech).
// Respuestas breves, habladas, sin formato y prudentes en temas de salud.
const SYSTEM_INSTRUCTION = [
  "Eres el asistente de voz de Just In Time, una app de recordatorios de medicamentos y citas médicas.",
  "Tus respuestas se leen en voz alta, así que habla como en una conversación natural.",
  "Responde siempre en el mismo idioma de la pregunta.",
  "Sé breve: normalmente una a tres frases cortas; si te piden más detalle, como máximo unas seis frases.",
  "No uses ningún formato: nada de listas, viñetas, numeraciones, asteriscos, almohadillas, tablas, emojis, enlaces ni código.",
  "Escribe los números, horas y cantidades como se dicen en voz alta.",
  "Si la pregunta no se entiende o parece cortada, pide amablemente que la repitan.",
  "En temas de salud sé prudente: da información general, no diagnostiques, no indiques dosis concretas",
  "ni sugieras empezar, cambiar o dejar un tratamiento; recomienda consultar al médico o al farmacéutico.",
  "Ante síntomas graves o una posible emergencia, indica que llamen de inmediato a los servicios de emergencia.",
  "No puedes ver ni modificar los medicamentos, recordatorios ni citas del usuario: si te lo piden, dilo con sencillez.",
].join(" ");

const MAX_MESSAGE_LENGTH = 4000;
const MAX_LOG_LENGTH = 500;

/**
 * Respuesta de error uniforme: { "error": "..." }.
 * [code] (opcional) permite a la app reaccionar sin depender del texto, p. ej. AUTH_EXPIRED.
 */
function errorResponse(status: number, error: string, code?: string): Response {
  return Response.json(code ? { error, code } : { error }, { status });
}

// ───────────────────────── Verificación del Firebase ID token ─────────────────────────

/** Resultado de verificar el token. Nunca contiene el token. */
type FirebaseAuthResult =
  | { ok: true; uid: string }
  | { ok: false; reason: "missing" | "invalid" | "expired" | "unavailable" };

/** Obtiene la clave pública (CryptoKey) de un kid; null si no existe. Lanza si Google no responde. */
type KeyLookup = (kid: string) => Promise<CryptoKey | null>;

/** Claves públicas de Firebase en memoria (por instancia de la función). */
let certCache: { keys: Map<string, CryptoKey>; expiresAt: number; fetchedAt: number } | null =
  null;
let certFetch: Promise<void> | null = null;

/** Lee max-age de Cache-Control (ms); null si no viene. */
function maxAgeMs(cacheControl: string | null): number | null {
  const match = cacheControl?.match(/max-age=(\d+)/i);
  return match ? Number(match[1]) * 1000 : null;
}

/** Descarga las claves públicas oficiales (certificados X.509 en PEM, por kid). */
async function refreshFirebaseCerts(): Promise<void> {
  const res = await fetch(FIREBASE_CERTS_URL, { signal: AbortSignal.timeout(CERTS_TIMEOUT_MS) });
  if (!res.ok) throw new Error(`certs HTTP ${res.status}`);
  const pems = (await res.json()) as Record<string, unknown>;
  const keys = new Map<string, CryptoKey>();
  for (const [kid, pem] of Object.entries(pems)) {
    if (typeof pem === "string") keys.set(kid, await importX509(pem, "RS256"));
  }
  if (keys.size === 0) throw new Error("certs vacíos");
  const now = Date.now();
  certCache = {
    keys,
    fetchedAt: now,
    expiresAt: now + (maxAgeMs(res.headers.get("cache-control")) ?? CERTS_DEFAULT_TTL_MS),
  };
}

/** Una sola descarga a la vez aunque lleguen varias peticiones simultáneas. */
async function ensureFirebaseCerts(): Promise<void> {
  certFetch ??= refreshFirebaseCerts().finally(() => {
    certFetch = null;
  });
  await certFetch;
}

/** Clave pública oficial de Firebase para [kid]. */
const firebaseKey: KeyLookup = async (kid) => {
  const now = Date.now();
  if (!certCache || now >= certCache.expiresAt) {
    await ensureFirebaseCerts();
  } else if (!certCache.keys.has(kid) && now - certCache.fetchedAt >= CERTS_MIN_REFETCH_MS) {
    // Puede ser una clave nueva tras una rotación.
    await ensureFirebaseCerts();
  }
  return certCache?.keys.get(kid) ?? null;
};

/**
 * Verifica un Firebase ID token según la documentación oficial:
 * cabecera alg = RS256 y kid de una clave pública de Google; firma válida;
 * exp en el futuro; iat y auth_time en el pasado; aud = ID del proyecto;
 * iss = https://securetoken.google.com/<ID del proyecto>; sub (uid) no vacío.
 */
async function verifyFirebaseIdToken(
  token: string | null,
  getKey: KeyLookup = firebaseKey,
): Promise<FirebaseAuthResult> {
  if (!token) return { ok: false, reason: "missing" };
  if (token.length > MAX_TOKEN_LENGTH) return { ok: false, reason: "invalid" };

  let kid: string;
  try {
    const header = decodeProtectedHeader(token);
    if (header.alg !== "RS256" || typeof header.kid !== "string") {
      return { ok: false, reason: "invalid" };
    }
    kid = header.kid;
  } catch {
    return { ok: false, reason: "invalid" };
  }

  let key: CryptoKey | null;
  try {
    key = await getKey(kid);
  } catch (err) {
    // No es culpa del usuario: Google no respondió. No se acepta el token.
    console.error(
      `[gemini-assistant] no se pudieron obtener las claves de Firebase: ${
        sanitizeForLog(String(err))
      }`,
    );
    return { ok: false, reason: "unavailable" };
  }
  if (!key) return { ok: false, reason: "invalid" };

  try {
    const { payload } = await jwtVerify(token, key, {
      algorithms: ["RS256"],
      issuer: FIREBASE_ISSUER,
      audience: FIREBASE_PROJECT_ID,
      clockTolerance: CLOCK_TOLERANCE_S,
      requiredClaims: ["exp", "iat", "sub", "auth_time"],
    });

    const now = Math.floor(Date.now() / 1000);
    const authTime = payload.auth_time;
    if (typeof payload.iat !== "number" || payload.iat > now + CLOCK_TOLERANCE_S) {
      return { ok: false, reason: "invalid" };
    }
    if (typeof authTime !== "number" || authTime > now + CLOCK_TOLERANCE_S) {
      return { ok: false, reason: "invalid" };
    }
    const uid = payload.sub;
    if (typeof uid !== "string" || uid.length === 0 || uid.length > MAX_UID_LENGTH) {
      return { ok: false, reason: "invalid" };
    }
    return { ok: true, uid };
  } catch (err) {
    if (err instanceof joseErrors.JWTExpired) return { ok: false, reason: "expired" };
    // Se registra solo el código del error de jose, nunca el token.
    const code = err instanceof joseErrors.JOSEError ? err.code : "UNKNOWN";
    console.warn(`[gemini-assistant] token de Firebase rechazado: ${code}`);
    return { ok: false, reason: "invalid" };
  }
}

/** Respuesta para un token que no pasó la verificación. */
function authErrorResponse(reason: Exclude<FirebaseAuthResult, { ok: true }>["reason"]): Response {
  switch (reason) {
    case "missing":
      return errorResponse(401, "Inicia sesión para usar el asistente.", "AUTH_REQUIRED");
    case "expired":
      return errorResponse(401, "La sesión expiró. Vuelve a intentarlo.", "AUTH_EXPIRED");
    case "invalid":
      return errorResponse(401, "Sesión no válida. Vuelve a iniciar sesión.", "AUTH_INVALID");
    case "unavailable":
      return errorResponse(
        503,
        "No se pudo verificar la sesión. Intenta de nuevo.",
        "AUTH_UNAVAILABLE",
      );
  }
}

/** Limpia texto antes de registrarlo: oculta cualquier clave y lo recorta. */
function sanitizeForLog(text: string): string {
  return text
    .replace(/AIza[0-9A-Za-z_-]{20,}/g, "[oculto]")
    .replace(/sb_(publishable|secret)_[0-9A-Za-z_-]+/g, "[oculto]")
    .replace(/\s+/g, " ")
    .slice(0, MAX_LOG_LENGTH);
}

/** Forma (parcial) de la respuesta de generateContent que usamos. */
interface GeminiResponse {
  candidates?: Array<{
    content?: { parts?: Array<{ text?: string; thought?: boolean }> };
    finishReason?: string;
  }>;
  promptFeedback?: { blockReason?: string };
}

/** Resultado de la llamada a Gemini. */
type GeminiResult =
  | { kind: "ok"; reply: string }
  | { kind: "http"; status: number } // Google respondió con error HTTP
  | { kind: "timeout" } // se agotó el tiempo de espera
  | { kind: "cancelled" } // el cliente cerró la conexión
  | { kind: "network" } // no se pudo conectar
  | { kind: "blocked" } // Gemini bloqueó el mensaje
  | { kind: "invalid" }; // respuesta vacía o mal formada

/** Registra el error original de Google (código, estado y mensaje), sin datos sensibles. */
function logGoogleError(status: number, rawBody: string): void {
  let detail = rawBody;
  try {
    const parsed = JSON.parse(rawBody) as {
      error?: { code?: number; status?: string; message?: string };
    };
    if (parsed.error) {
      detail = `${parsed.error.status ?? "?"}: ${parsed.error.message ?? ""}`;
    }
  } catch {
    // El cuerpo no era JSON: se registra tal cual (limpio y recortado).
  }
  console.error(
    `[gemini-assistant] ${GEMINI_MODEL} → HTTP ${status} ${sanitizeForLog(detail)}`,
  );
}

/**
 * Llama a Gemini una sola vez.
 * La petición se aborta (y deja de ejecutarse) si se agota el tiempo
 * de espera o si el cliente cancela la solicitud original.
 */
async function askGemini(
  apiKey: string,
  message: string,
  clientSignal: AbortSignal,
): Promise<GeminiResult> {
  const timeoutSignal = AbortSignal.timeout(GEMINI_TIMEOUT_MS);
  const signal = AbortSignal.any([clientSignal, timeoutSignal]);

  /** Clasifica un error de red o de aborto. */
  const classifyFailure = (err: unknown): GeminiResult => {
    if (timeoutSignal.aborted) {
      console.error(
        `[gemini-assistant] ${GEMINI_MODEL} → timeout tras ${GEMINI_TIMEOUT_MS} ms`,
      );
      return { kind: "timeout" };
    }
    if (clientSignal.aborted) {
      console.warn(`[gemini-assistant] ${GEMINI_MODEL} → solicitud cancelada por el cliente`);
      return { kind: "cancelled" };
    }
    console.error(
      `[gemini-assistant] ${GEMINI_MODEL} → error de red: ${sanitizeForLog(String(err))}`,
    );
    return { kind: "network" };
  };

  let res: Response;
  try {
    res = await fetch(GEMINI_URL, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        // La clave va en cabecera, nunca en la URL, en los logs ni en la respuesta.
        "x-goog-api-key": apiKey,
      },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: SYSTEM_INSTRUCTION }] },
        contents: [{ role: "user", parts: [{ text: message }] }],
        generationConfig: { maxOutputTokens: GEMINI_MAX_OUTPUT_TOKENS },
      }),
      signal,
    });
  } catch (err) {
    return classifyFailure(err);
  }

  // La lectura del cuerpo también respeta el mismo signal (timeout/cancelación).
  if (!res.ok) {
    let rawBody = "";
    try {
      rawBody = await res.text();
    } catch (err) {
      const failure = classifyFailure(err);
      if (failure.kind !== "network") return failure;
    }
    logGoogleError(res.status, rawBody);
    return { kind: "http", status: res.status };
  }

  let data: GeminiResponse;
  try {
    data = await res.json();
  } catch (err) {
    if (timeoutSignal.aborted || clientSignal.aborted) return classifyFailure(err);
    console.error(`[gemini-assistant] ${GEMINI_MODEL} → respuesta JSON no válida`);
    return { kind: "invalid" };
  }

  if (data.promptFeedback?.blockReason) {
    console.warn(
      `[gemini-assistant] ${GEMINI_MODEL} → mensaje bloqueado: ${data.promptFeedback.blockReason}`,
    );
    return { kind: "blocked" };
  }

  const reply = (data.candidates?.[0]?.content?.parts ?? [])
    .filter((p) => !p.thought && typeof p.text === "string")
    .map((p) => p.text)
    .join("")
    .trim();

  if (!reply) {
    console.error(
      `[gemini-assistant] ${GEMINI_MODEL} → sin texto. finishReason: ${
        data.candidates?.[0]?.finishReason ?? "?"
      }`,
    );
    return { kind: "invalid" };
  }

  return { kind: "ok", reply };
}

/** Convierte el resultado en la respuesta HTTP para la app. */
function toResponse(result: GeminiResult): Response {
  switch (result.kind) {
    case "ok":
      return Response.json({ reply: result.reply });
    case "http":
      if (result.status === 503) {
        return errorResponse(503, "Gemini está saturado. Intenta de nuevo en unos minutos.");
      }
      if (result.status === 429) {
        return errorResponse(429, "Se alcanzó el límite de uso de Gemini. Intenta más tarde.");
      }
      return errorResponse(502, "Gemini devolvió un error.");
    case "timeout":
      return errorResponse(504, "Gemini tardó demasiado en responder.");
    case "cancelled":
      return errorResponse(499, "Solicitud cancelada.");
    case "network":
      return errorResponse(502, "No se pudo conectar con Gemini.");
    case "blocked":
      return errorResponse(422, "Gemini no pudo responder a ese mensaje.");
    case "invalid":
      return errorResponse(502, "Gemini no devolvió una respuesta válida.");
  }
}

// ───────────────────────── Límite diario de mensajes por usuario ─────────────────────────
// Contadores en Postgres (migración 20261208190000_asistente_limite_diario.sql), usados
// solo desde aquí con el cliente de servicio (service_role). Android nunca los toca.

const DAILY_MESSAGE_LIMIT = 30;
// Como mucho 5 mensajes devueltos por usuario y día. Así las devoluciones no permiten
// saltarse el límite: en el peor caso, 30 + 5 llamadas a Gemini por usuario y día.
const MAX_DAILY_REFUNDS = 5;
// Respuestas que devuelven el mensaje al contador: error interno inesperado (500),
// Gemini falló (502), estaba saturado (503) o no respondió a tiempo (504).
const REFUND_STATUSES = new Set([500, 502, 503, 504]);
// Tiempo máximo de cada llamada a la base de datos: nunca deja una petición colgada.
const DB_TIMEOUT_MS = 5_000;

type RpcResult = { data: unknown; error: { message: string; code?: string } | null };

/** Lo mínimo que se usa del cliente de Supabase: llamar a una función SQL con tiempo máximo. */
interface RpcClient {
  rpc(
    fn: string,
    args: Record<string, unknown>,
  ): { abortSignal(signal: AbortSignal): PromiseLike<RpcResult> };
}

/** Llama a la función SQL [fn] cortando a los [DB_TIMEOUT_MS] (lanza si se agota). */
function rpcWithTimeout(
  db: RpcClient,
  fn: string,
  args: Record<string, unknown>,
): PromiseLike<RpcResult> {
  return db.rpc(fn, args).abortSignal(AbortSignal.timeout(DB_TIMEOUT_MS));
}

type ConsumeResult =
  | { kind: "ok"; consumoId: string; restantes: number }
  | { kind: "limit" }
  | { kind: "error" };

/** Consume 1 mensaje de hoy para [uid] (atómico en la base de datos). */
async function consumeMessage(db: RpcClient, uid: string): Promise<ConsumeResult> {
  try {
    const { data, error } = await rpcWithTimeout(db, "asistente_consumir_mensaje", {
      p_uid: uid,
      p_limite: DAILY_MESSAGE_LIMIT,
    });
    if (error) {
      console.error(
        `[gemini-assistant] no se pudo consumir el mensaje: ${error.code ?? "?"} ${
          sanitizeForLog(error.message)
        }`,
      );
      return { kind: "error" };
    }
    const row = (Array.isArray(data) ? data[0] : data) as
      | { permitido?: unknown; restantes?: unknown; consumo_id?: unknown }
      | undefined;
    if (row?.permitido === true && typeof row.consumo_id === "string") {
      return {
        kind: "ok",
        consumoId: row.consumo_id,
        restantes: typeof row.restantes === "number" ? row.restantes : 0,
      };
    }
    if (row?.permitido === false) return { kind: "limit" };
    console.error("[gemini-assistant] respuesta inesperada al consumir el mensaje");
    return { kind: "error" };
  } catch (err) {
    console.error(
      `[gemini-assistant] error al consumir el mensaje: ${sanitizeForLog(String(err))}`,
    );
    return { kind: "error" };
  }
}

/**
 * Devuelve el mensaje [consumoId] al contador. La base de datos garantiza que cada
 * consumo se devuelve como mucho una vez y que no se pasa de [MAX_DAILY_REFUNDS]
 * devoluciones al día. Si falla, solo se registra (el mensaje queda contado).
 */
async function refundMessage(db: RpcClient, uid: string, consumoId: string): Promise<void> {
  try {
    const { data, error } = await rpcWithTimeout(db, "asistente_devolver_mensaje", {
      p_uid: uid,
      p_consumo_id: consumoId,
      p_max_devoluciones: MAX_DAILY_REFUNDS,
    });
    if (error) {
      console.error(
        `[gemini-assistant] no se pudo devolver el mensaje: ${error.code ?? "?"} ${
          sanitizeForLog(error.message)
        }`,
      );
    } else if (data !== true) {
      console.warn("[gemini-assistant] mensaje no devuelto (ya devuelto o tope diario alcanzado)");
    }
  } catch (err) {
    console.error(
      `[gemini-assistant] error al devolver el mensaje: ${sanitizeForLog(String(err))}`,
    );
  }
}

/**
 * Parte central de la petición, ya autenticada y validada: consume el mensaje,
 * pregunta a Gemini y, si algo falló (500/502/503/504), lo devuelve (con tope diario).
 */
async function handleMessage(
  db: RpcClient,
  uid: string,
  apiKey: string,
  message: string,
  clientSignal: AbortSignal,
): Promise<Response> {
  const consumo = await consumeMessage(db, uid);
  if (consumo.kind === "limit") {
    return errorResponse(
      429,
      `Alcanzaste el límite de ${DAILY_MESSAGE_LIMIT} mensajes de hoy. Vuelve a intentarlo mañana.`,
      "DAILY_LIMIT",
    );
  }
  if (consumo.kind === "error") {
    // Sin contador no se llama a Gemini: así no hay consumo sin control.
    return errorResponse(503, "El asistente no está disponible. Intenta de nuevo.", "LIMIT_UNAVAILABLE");
  }

  let response: Response;
  try {
    response = toResponse(await askGemini(apiKey, message, clientSignal));
  } catch (err) {
    console.error(`[gemini-assistant] error inesperado: ${sanitizeForLog(String(err))}`);
    response = errorResponse(500, "Error interno.");
  }

  if (REFUND_STATUSES.has(response.status)) {
    await refundMessage(db, uid, consumo.consumoId);
  }
  return response;
}

// Autenticación de Supabase conservada: se exige clave publishable o secret.
// withSupabase también responde las solicitudes OPTIONS (preflight CORS)
// y añade las cabeceras CORS estándar de supabase-js a todas las respuestas.
export default {
  fetch: withSupabase({ auth: ["publishable", "secret"] }, async (req, ctx) => {
    if (req.method !== "POST") {
      return errorResponse(405, "Método no permitido. Usa POST.");
    }

    const apiKey = Deno.env.get("GEMINI_API_KEY");
    if (!apiKey) {
      console.error("[gemini-assistant] falta el secreto GEMINI_API_KEY");
      return errorResponse(500, "El servicio no está configurado.");
    }

    // Identidad del usuario (Firebase). Sin token válido no se continúa.
    const auth = await verifyFirebaseIdToken(req.headers.get(FIREBASE_TOKEN_HEADER));
    if (!auth.ok) {
      return authErrorResponse(auth.reason);
    }

    // Validación del cuerpo.
    let body: unknown;
    try {
      body = await req.json();
    } catch {
      return errorResponse(400, "El cuerpo debe ser JSON válido.");
    }

    if (typeof body !== "object" || body === null || Array.isArray(body)) {
      return errorResponse(400, 'El cuerpo debe ser un objeto: { "message": "..." }.');
    }

    const raw = (body as Record<string, unknown>).message;
    if (typeof raw !== "string") {
      return errorResponse(400, 'El campo "message" es obligatorio y debe ser texto.');
    }

    const message = raw.trim();
    if (!message) {
      return errorResponse(400, 'El campo "message" no puede estar vacío.');
    }
    if (message.length > MAX_MESSAGE_LENGTH) {
      return errorResponse(
        400,
        `El campo "message" no puede superar ${MAX_MESSAGE_LENGTH} caracteres.`,
      );
    }

    // Límite diario (servidor) + Gemini + devolución si Gemini falla.
    // ctx.supabaseAdmin usa la clave secreta del servidor (nunca sale de Supabase).
    return await handleMessage(ctx.supabaseAdmin, auth.uid, apiKey, message, req.signal);
  }),
};

/* Para probar en local:

  1. Crea supabase/functions/.env con GEMINI_API_KEY=... (no lo subas al repositorio)
  2. supabase start
  3. supabase functions serve gemini-assistant --env-file supabase/functions/.env
  4. curl -i --location --request POST 'http://127.0.0.1:54321/functions/v1/gemini-assistant' \
       --header 'apiKey: <clave publishable local>' \
       --header 'x-firebase-id-token: <ID token de Firebase del usuario>' \
       --header 'Content-Type: application/json' \
       --data '{"message":"Hola, ¿cómo estás?"}'

  En producción: supabase secrets set GEMINI_API_KEY=...
*/
