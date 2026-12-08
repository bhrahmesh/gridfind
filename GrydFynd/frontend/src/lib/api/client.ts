// ============================================================
// GrydFynd Frontend — API Client Configuration (Phase 2)
// ============================================================

export function getApiBaseUrl(): string {
  const configured = process.env.NEXT_PUBLIC_API_BASE_URL;
  if (
    typeof window !== 'undefined' &&
    window.location.port === '3001' &&
    (!configured || configured === 'http://localhost:8080')
  ) {
    return `${window.location.protocol}//${window.location.hostname}:8081`;
  }
  return configured || 'http://localhost:8080';
}

export type ApiResponse<T> =
  | { ok: true; data: T; status: number }
  | { ok: false; error: string; status?: number };

// In-memory access token storage (stateless XSS protection)
let inMemoryAccessToken: string | null = null;

export function setAccessToken(token: string | null) {
  inMemoryAccessToken = token;
}

export function getAccessToken(): string | null {
  return inMemoryAccessToken;
}

/**
 * Base fetch wrapper.
 * Automatically attaches Authorization header if token exists.
 * Sends cookies with credentials: 'include'.
 */
export async function apiFetch<T>(
  path: string,
  options?: RequestInit
): Promise<ApiResponse<T>> {
  try {
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      ...(options?.headers as Record<string, string>),
    };

    if (inMemoryAccessToken && !headers['Authorization']) {
      headers['Authorization'] = `Bearer ${inMemoryAccessToken}`;
    }

    const response = await fetch(`${getApiBaseUrl()}${path}`, {
      ...options,
      headers,
      credentials: 'include', // Sends HttpOnly refresh cookies
    });

    if (!response.ok) {
      let errorMessage = `HTTP ${response.status}: ${response.statusText}`;
      try {
        const errorData = await response.json();
        if (errorData.message) {
          errorMessage = errorData.message;
        }
      } catch {
        // Response was not JSON
      }
      return {
        ok: false,
        error: errorMessage,
        status: response.status,
      };
    }

    const data: T = await response.json();
    return { ok: true, data, status: response.status };
  } catch (err) {
    const message =
      err instanceof TypeError && err.message.includes('fetch')
        ? `Backend unreachable — is the server running on ${getApiBaseUrl()}?`
        : err instanceof Error
          ? err.message
          : 'Unknown network error';
    return { ok: false, error: message };
  }
}

export interface HealthResponse {
  status: string;
  service: string;
}

export async function fetchBackendHealth(): Promise<ApiResponse<HealthResponse>> {
  return apiFetch<HealthResponse>('/api/v1/health');
}
