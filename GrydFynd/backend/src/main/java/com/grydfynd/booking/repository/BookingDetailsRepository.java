package com.grydfynd.booking.repository;

import com.grydfynd.booking.entity.BookingDetails;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface BookingDetailsRepository extends JpaRepository<BookingDetails, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT bd FROM BookingDetails bd WHERE bd.id = :id")
    Optional<BookingDetails> findByIdForUpdate(@Param("id") UUID id);

    Optional<BookingDetails> findByReservationId(UUID reservationId);

    Optional<BookingDetails> findByBookingReference(String bookingReference);

    @Query("""
        SELECT CASE WHEN COUNT(bd) > 0 THEN true ELSE false END
        FROM BookingDetails bd
        WHERE bd.tenant.id = :tenantId
          AND bd.bookingSource = com.grydfynd.booking.enums.BookingSource.EXTERNAL
          AND LOWER(bd.externalPlatformName) = LOWER(:platformName)
          AND LOWER(bd.externalBookingReference) = LOWER(:externalRef)
        """)
    boolean existsDuplicateExternalReference(
        @Param("tenantId") UUID tenantId,
        @Param("platformName") String platformName,
        @Param("externalRef") String externalRef
    );

    @Query("""
        SELECT bd FROM BookingDetails bd
        JOIN FETCH bd.reservation r
        JOIN FETCH r.ground g
        JOIN FETCH g.venue v
        WHERE bd.customer.id = :customerId
        ORDER BY bd.createdAt DESC
        """)
    Page<BookingDetails> findByCustomerIdWithDetails(
        @Param("customerId") UUID customerId,
        Pageable pageable
    );

    @Query("""
        SELECT bd FROM BookingDetails bd
        JOIN FETCH bd.reservation r
        JOIN FETCH r.ground g
        JOIN FETCH g.venue v
        JOIN FETCH g.sport
        LEFT JOIN FETCH bd.customer
        LEFT JOIN FETCH bd.createdByUser
        WHERE bd.id = :id
        """)
    Optional<BookingDetails> findByIdWithFullDetails(@Param("id") UUID id);

    @Query("""
        SELECT bd FROM BookingDetails bd
        JOIN FETCH bd.reservation r
        JOIN FETCH r.ground g
        JOIN FETCH g.venue v
        JOIN FETCH g.sport
        LEFT JOIN FETCH bd.customer
        LEFT JOIN FETCH bd.createdByUser
        WHERE r.id = :reservationId
        """)
    Optional<BookingDetails> findByReservationIdWithFullDetails(@Param("reservationId") UUID reservationId);
}
