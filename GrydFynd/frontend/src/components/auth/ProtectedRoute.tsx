'use client';

import React, { useEffect } from 'react';
import { useRouter } from 'next/navigation';
import { useAuth } from '@/hooks/useAuth';
import { RoleType, TenantMembership } from '@/types/auth';

interface ProtectedRouteProps {
  children: React.ReactNode;
  allowedRoles?: RoleType[];
}

export function ProtectedRoute({ children, allowedRoles }: ProtectedRouteProps) {
  const { user, isLoading, isAuthenticated } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (!isLoading) {
      if (!isAuthenticated) {
        if (typeof window !== 'undefined' && window.location.pathname !== '/login') {
          sessionStorage.setItem('returnUrl', window.location.pathname + window.location.search);
        }
        router.push('/login');
      } else if (allowedRoles && allowedRoles.length > 0) {
        const userGlobalRoles: RoleType[] = user?.globalRoles || [];
        const userTenantRoles: RoleType[] = user?.memberships?.map((m: TenantMembership) => m.role) || [];
        const allUserRoles: RoleType[] = [...userGlobalRoles, ...userTenantRoles];

        const hasAllowedRole = allowedRoles.some((r) => allUserRoles.includes(r));
        if (!hasAllowedRole) {
          router.push('/');
        }
      }
    }
  }, [isLoading, isAuthenticated, user, allowedRoles, router]);

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-gray-50">
        <div className="flex flex-col items-center gap-3">
          <div className="w-10 h-10 border-4 border-brand-500 border-t-transparent rounded-full animate-spin"></div>
          <p className="text-sm text-gray-500 font-medium">Verifying authorization...</p>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    return null;
  }

  if (allowedRoles && allowedRoles.length > 0) {
    const userGlobalRoles: RoleType[] = user?.globalRoles || [];
    const userTenantRoles: RoleType[] = user?.memberships?.map((m: TenantMembership) => m.role) || [];
    const allUserRoles: RoleType[] = [...userGlobalRoles, ...userTenantRoles];

    const hasAllowedRole = allowedRoles.some((r) => allUserRoles.includes(r));
    if (!hasAllowedRole) {
      return null;
    }
  }

  return <>{children}</>;
}
