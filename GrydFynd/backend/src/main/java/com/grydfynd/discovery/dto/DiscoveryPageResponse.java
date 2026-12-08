package com.grydfynd.discovery.dto;

import java.util.List;

public class DiscoveryPageResponse {

    private List<VenueSummaryDto> venues;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    private String searchMode; // "GENERAL" or "AVAILABILITY_AWARE"

    public DiscoveryPageResponse() {}

    public DiscoveryPageResponse(List<VenueSummaryDto> venues, int page, int size,
                                  long totalElements, String searchMode) {
        this.venues = venues;
        this.page = page;
        this.size = size;
        this.totalElements = totalElements;
        this.totalPages = (int) Math.ceil((double) totalElements / size);
        this.searchMode = searchMode;
    }

    public List<VenueSummaryDto> getVenues() { return venues; }
    public void setVenues(List<VenueSummaryDto> venues) { this.venues = venues; }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }

    public int getSize() { return size; }
    public void setSize(int size) { this.size = size; }

    public long getTotalElements() { return totalElements; }
    public void setTotalElements(long totalElements) { this.totalElements = totalElements; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int totalPages) { this.totalPages = totalPages; }

    public String getSearchMode() { return searchMode; }
    public void setSearchMode(String searchMode) { this.searchMode = searchMode; }
}
