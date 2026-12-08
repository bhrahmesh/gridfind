package com.grydfynd.tenant.dto;

import java.util.List;
import java.util.UUID;

public class UpdateStaffPermissionsRequest {

    private Boolean canCollectOfflinePayments;
    private List<UUID> assignedGroundIds;

    public Boolean getCanCollectOfflinePayments() { return canCollectOfflinePayments; }
    public void setCanCollectOfflinePayments(Boolean canCollectOfflinePayments) {
        this.canCollectOfflinePayments = canCollectOfflinePayments;
    }

    public List<UUID> getAssignedGroundIds() { return assignedGroundIds; }
    public void setAssignedGroundIds(List<UUID> assignedGroundIds) { this.assignedGroundIds = assignedGroundIds; }
}
