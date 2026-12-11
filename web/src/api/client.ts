/**
 * fetch for /api: the session is the HttpOnly cookie; X-Nyam-Client marks requests as the app's own (the server's
 * CSRF check). Errors carry the server's code, a key of the i18n strings (error.<code>).
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
  ) {
    super(code);
  }
}

export async function api<T>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> {
  const form = init.body instanceof FormData;
  const res = await fetch(path, {
    method: init.method ?? (init.body === undefined ? "GET" : "POST"),
    credentials: "same-origin",
    headers: {
      "X-Nyam-Client": "web",
      ...(init.body === undefined || form ? {} : { "Content-Type": "application/json" }),
    },
    body: init.body === undefined ? undefined : form ? (init.body as FormData) : JSON.stringify(init.body),
  });
  if (!res.ok) {
    let code = "generic";
    try {
      const data = (await res.json()) as { error?: string };
      if (typeof data.error === "string") code = data.error;
    } catch {
      /* not JSON */
    }
    throw new ApiError(res.status, code);
  }
  if (res.status === 204 || res.headers.get("content-length") === "0") return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}
