package com.grydfynd.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolveReconciliationCaseRequest(
        @NotBlank @Size(max = 2000) String resolutionNotes,
        Boolean adminOverride
) {}
