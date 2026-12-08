package com.grydfynd.pos.dto;

import java.util.List;

public class PosBookingListResponse {

    private List<AssistedBookingResponse> bookings;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;

    public PosBookingListResponse() {}

    public PosBookingListResponse(List<AssistedBookingResponse> bookings, int page, int size, long totalElements, int totalPages) {
        this.bookings = bookings;
        this.page = page;
        this.size = size;
        this.totalElements = totalElements;
        this.totalPages = totalPages;
    }

    public List<AssistedBookingResponse> getBookings() { return bookings; }
    public void setBookings(List<AssistedBookingResponse> bookings) { this.bookings = bookings; }
    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }
    public int getSize() { return size; }
    public void setSize(int size) { this.size = size; }
    public long getTotalElements() { return totalElements; }
    public void setTotalElements(long totalElements) { this.totalElements = totalElements; }
    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int totalPages) { this.totalPages = totalPages; }
}
