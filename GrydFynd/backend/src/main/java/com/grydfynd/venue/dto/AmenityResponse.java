package com.grydfynd.venue.dto;

import java.util.UUID;

public class AmenityResponse {
    private UUID id;
    private String name;
    private String code;
    private String icon;
    private int sortOrder;

    public AmenityResponse() {}

    public AmenityResponse(UUID id, String name, String code, String icon, int sortOrder) {
        this.id = id;
        this.name = name;
        this.code = code;
        this.icon = icon;
        this.sortOrder = sortOrder;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getIcon() { return icon; }
    public void setIcon(String icon) { this.icon = icon; }

    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
}
