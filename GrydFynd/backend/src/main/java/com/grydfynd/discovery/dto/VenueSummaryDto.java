package com.grydfynd.discovery.dto;

import java.util.List;
import java.util.UUID;

public class VenueSummaryDto {

    private UUID venueId;
    private String venueName;
    private String slug;
    private String description;
    private String city;
    private String state;
    private String addressLine1;
    private String coverImageUrl;
    private List<String> supportedSports;
    private List<String> amenities;
    private int eligibleGroundCount;
    private Integer startingPricePaise;
    private String startingPriceDisplay;
    private String currency = "INR";
    private Double distanceMeters;
    private Double latitude;
    private Double longitude;
    private String availabilityNote;

    public VenueSummaryDto() {}

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }

    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getState() { return state; }
    public void setState(String state) { this.state = state; }

    public String getAddressLine1() { return addressLine1; }
    public void setAddressLine1(String addressLine1) { this.addressLine1 = addressLine1; }

    public String getCoverImageUrl() { return coverImageUrl; }
    public void setCoverImageUrl(String coverImageUrl) { this.coverImageUrl = coverImageUrl; }

    public List<String> getSupportedSports() { return supportedSports; }
    public void setSupportedSports(List<String> supportedSports) { this.supportedSports = supportedSports; }

    public List<String> getAmenities() { return amenities; }
    public void setAmenities(List<String> amenities) { this.amenities = amenities; }

    public int getEligibleGroundCount() { return eligibleGroundCount; }
    public void setEligibleGroundCount(int eligibleGroundCount) { this.eligibleGroundCount = eligibleGroundCount; }

    public Integer getStartingPricePaise() { return startingPricePaise; }
    public void setStartingPricePaise(Integer startingPricePaise) { this.startingPricePaise = startingPricePaise; }

    public String getStartingPriceDisplay() { return startingPriceDisplay; }
    public void setStartingPriceDisplay(String startingPriceDisplay) { this.startingPriceDisplay = startingPriceDisplay; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public Double getDistanceMeters() { return distanceMeters; }
    public void setDistanceMeters(Double distanceMeters) { this.distanceMeters = distanceMeters; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public String getAvailabilityNote() { return availabilityNote; }
    public void setAvailabilityNote(String availabilityNote) { this.availabilityNote = availabilityNote; }
}
