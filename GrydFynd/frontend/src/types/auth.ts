export type RoleType =
  | 'CUSTOMER'
  | 'VENUE_OWNER'
  | 'VENUE_MANAGER'
  | 'GROUND_STAFF'
  | 'PLATFORM_ADMIN'
  | 'FINANCE_MANAGER'
  | 'ACADEMY_MANAGER'
  | 'TOURNAMENT_ORGANIZER'
  | 'TEAM_CAPTAIN';

export type AccountStatus = 'ACTIVE' | 'SUSPENDED' | 'DELETED';
export type MembershipStatus = 'ACTIVE' | 'REVOKED';
export type TenantStatus = 'ACTIVE' | 'SUSPENDED' | 'DELETED';

export interface TenantMembership {
  tenantId: string;
  businessName: string;
  role: RoleType;
  membershipStatus: MembershipStatus;
  canCollectOfflinePayments?: boolean;
}

export interface UserSummary {
  id: string;
  email: string;
  fullName: string;
  phone: string | null;
  emailVerified: boolean;
  accountStatus: AccountStatus;
  globalRoles: RoleType[];
  memberships: TenantMembership[];
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserSummary;
}

export interface Tenant {
  id: string;
  ownerUserId: string;
  businessName: string;
  businessEmail: string | null;
  businessPhone: string | null;
  city: string;
  state: string;
  tenantStatus: TenantStatus;
  createdAt: string;
}

export interface TenantMember {
  id: string;
  userId: string;
  fullName: string;
  email: string;
  role: RoleType;
  membershipStatus: MembershipStatus;
  createdAt: string;
}
