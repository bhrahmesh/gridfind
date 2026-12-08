package com.grydfynd.booking.dto;

import java.util.List;

public class BookingListResponse {

    private List<BookingResponse> bookings;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;

    public BookingListResponse() {}

    public BookingListResponse(List<BookingResponse> bookings, int page, int size,
                               long totalElements, int totalPages) {
        this.bookings = bookings;
        this.page = page;
        this.size = size;
        this.totalElements = totalElements;
        this.totalPages = totalPages;
    }

    public List<BookingResponse> getBookings() { return bookings; }
    public void setBookings(List<BookingResponse> bookings) { this.bookings = bookings; }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }

    public int getSize() { return size; }
    public void setSize(int size) { this.size = size; }

    public long getTotalElements() { return totalElements; }
    public void setTotalElements(long totalElements) { this.totalElements = totalElements; }

    public int getTotalPages() { return totalPages; }
    public void setTotalPages(int totalPages) { this.totalPages = totalPages; }
}
