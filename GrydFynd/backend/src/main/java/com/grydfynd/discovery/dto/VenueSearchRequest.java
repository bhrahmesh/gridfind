package com.grydfynd.discovery.dto;

import com.grydfynd.discovery.enums.SortMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public class VenueSearchRequest {

    @Size(max = 200)
    private String q;

    @Size(max = 100)
    private String city;

    @Size(max = 50)
    private String sport;

    private Double latitude;
    private Double longitude;

    @Min(1) @Max(100)
    private Double radiusKm = 25.0;

    @Min(0)
    private Integer minPricePaise;

    @Min(0)
    private Integer maxPricePaise;

    private List<UUID> amenityIds;

    /** ISO date YYYY-MM-DD — triggers availability-aware search */
    private String date;

    /** HH:mm local time for availability-aware search */
    private String startTime;
    private String endTime;

    private SortMode sort = SortMode.RELEVANCE;

    @Min(0)
    private int page = 0;

    @Min(1) @Max(50)
    private int size = 12;

    public VenueSearchRequest() {}

    public String getQ() { return q; }
    public void setQ(String q) { this.q = q; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getSport() { return sport; }
    public void setSport(String sport) { this.sport = sport; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public Double getRadiusKm() { return radiusKm; }
    public void setRadiusKm(Double radiusKm) { this.radiusKm = radiusKm != null ? radiusKm : 25.0; }

    public Integer getMinPricePaise() { return minPricePaise; }
    public void setMinPricePaise(Integer minPricePaise) { this.minPricePaise = minPricePaise; }

    public Integer getMaxPricePaise() { return maxPricePaise; }
    public void setMaxPricePaise(Integer maxPricePaise) { this.maxPricePaise = maxPricePaise; }

    public List<UUID> getAmenityIds() { return amenityIds; }
    public void setAmenityIds(List<UUID> amenityIds) { this.amenityIds = amenityIds; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public String getStartTime() { return startTime; }
    public void setStartTime(String startTime) { this.startTime = startTime; }

    public String getEndTime() { return endTime; }
    public void setEndTime(String endTime) { this.endTime = endTime; }

    public SortMode getSort() { return sort; }
    public void setSort(SortMode sort) { this.sort = sort != null ? sort : SortMode.RELEVANCE; }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = Math.max(0, page); }

    public int getSize() { return size; }
    public void setSize(int size) { this.size = (size < 1 || size > 50) ? 12 : size; }

    /** True when both lat/lng provided */
    public boolean hasLocation() {
        return latitude != null && longitude != null;
    }

    /** True when date+startTime+endTime all provided — triggers availability-aware mode */
    public boolean isAvailabilityAware() {
        return date != null && !date.isBlank() && startTime != null && !startTime.isBlank()
                && endTime != null && !endTime.isBlank();
    }
}
