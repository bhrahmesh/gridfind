package com.grydfynd.calendar.realtime;

import java.util.UUID;

public record TenantMembershipRevokedEvent(UUID tenantId, UUID userId) {}
