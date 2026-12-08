// ============================================================
// GrydFynd — Shared TypeScript Types (Phase 1)
// ============================================================
// Add domain types here as modules are built in later phases.
// Keep types close to their feature module; use this file only
// for truly shared/global types.
// ============================================================

export interface ApiError {
  timestamp: string;
  status: number;
  error: string;
  message: string;
}

export interface PaginatedResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
  first: boolean;
  last: boolean;
}
