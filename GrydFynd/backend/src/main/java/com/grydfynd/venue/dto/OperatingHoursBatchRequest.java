package com.grydfynd.venue.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public class OperatingHoursBatchRequest {

    @NotEmpty(message = "Operating hours schedule cannot be empty")
    @Valid
    private List<OperatingHoursItemDto> schedule;

    public OperatingHoursBatchRequest() {}

    public List<OperatingHoursItemDto> getSchedule() { return schedule; }
    public void setSchedule(List<OperatingHoursItemDto> schedule) { this.schedule = schedule; }
}
