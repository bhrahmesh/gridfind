package com.grydfynd.calendar.service;

import com.grydfynd.calendar.dto.CalendarSummaryResponse;
import com.grydfynd.calendar.repository.CalendarQueryRepository;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.OperatingHours;
import com.grydfynd.venue.repository.OperatingHoursRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/**
 * Computes bounded operational calendar metrics without double-counting
 * and without fabricating financial revenue.
 */
@Service
public class CalendarSummaryService {

    private final CalendarQueryService calendarQueryService;
    private final CalendarQueryRepository calendarQueryRepository;
    private final OperatingHoursRepository operatingHoursRepository;

    public CalendarSummaryService(
            CalendarQueryService calendarQueryService,
            CalendarQueryRepository calendarQueryRepository,
            OperatingHoursRepository operatingHoursRepository) {
        this.calendarQueryService = calendarQueryService;
        this.calendarQueryRepository = calendarQueryRepository;
        this.operatingHoursRepository = operatingHoursRepository;
    }

    private record InstantWindow(Instant start, Instant end) {}

    @Transactional(readOnly = true)
    public CalendarSummaryResponse getSummary(
            UUID actorUserId,
            UUID tenantId,
            UUID venueId,
            Instant from,
            Instant to,
            List<UUID> groundIds,
            List<UUID> sportIds,
            List<String> rawStatuses,
            List<String> rawSources) {

        CalendarQueryService.ValidatedCalendarScope scope = calendarQueryService.validateAndResolveScope(
                actorUserId, tenantId, venueId, from, to, groundIds, sportIds, rawStatuses, rawSources);

        List<Ground> effectiveGrounds = filterGroundsBySport(scope.selectedGrounds(), scope.sportIds());
        List<UUID> effectiveGroundIds = effectiveGrounds.stream().map(Ground::getId).toList();

        List<CalendarQueryRepository.CalendarReservationRow> rows =
                calendarQueryRepository.findReservationsInRange(
                        tenantId,
                        effectiveGroundIds,
                        scope.from(),
                        scope.to(),
                        scope.sportIds(),
                        scope.statuses(),
                        scope.sources());

        List<OperatingHours> allHours =
                operatingHoursRepository.findAllByVenueIdIncludingGrounds(scope.venue().getId());

        Map<UUID, List<InstantWindow>> groundOperatingWindows =
                buildOperatingWindowsPerGround(effectiveGrounds, allHours, scope.from(), scope.to(), scope.zoneId());

        long scheduledOpMin = 0;
        for (List<InstantWindow> windows : groundOperatingWindows.values()) {
            for (InstantWindow w : windows) {
                scheduledOpMin += Duration.between(w.start(), w.end()).toMinutes();
            }
        }

        long confirmedCount = 0;
        long heldCount = 0;
        long paymentPendingCount = 0;
        long maintenanceCount = 0;
        long cancelledCount = 0;
        long expiredCount = 0;

        long confirmedOpMin = 0;
        long heldOpMin = 0;
        long paymentPendingOpMin = 0;
        long maintenanceOpMin = 0;

        long confirmedTotalMin = 0;
        long heldTotalMin = 0;
        long maintenanceTotalMin = 0;

        for (CalendarQueryRepository.CalendarReservationRow row : rows) {
            Instant clippedStart = row.startTime().isAfter(scope.from()) ? row.startTime() : scope.from();
            Instant clippedEnd = row.endTime().isBefore(scope.to()) ? row.endTime() : scope.to();
            if (!clippedStart.isBefore(clippedEnd)) {
                continue;
            }

            long clippedMin = Duration.between(clippedStart, clippedEnd).toMinutes();
            List<InstantWindow> opWindows = groundOperatingWindows.getOrDefault(row.groundId(), List.of());
            long opIntersectMin = intersectMinutes(clippedStart, clippedEnd, opWindows);

            ReservationStatus status = ReservationStatus.valueOf(row.reservationStatus());
            switch (status) {
                case CONFIRMED -> {
                    confirmedCount++;
                    confirmedTotalMin += clippedMin;
                    confirmedOpMin += opIntersectMin;
                }
                case HELD -> {
                    heldCount++;
                    heldTotalMin += clippedMin;
                    heldOpMin += opIntersectMin;
                }
                case PAYMENT_PENDING -> {
                    paymentPendingCount++;
                    paymentPendingOpMin += opIntersectMin;
                }
                case MAINTENANCE -> {
                    maintenanceCount++;
                    maintenanceTotalMin += clippedMin;
                    maintenanceOpMin += opIntersectMin;
                }
                case CANCELLED -> cancelledCount++;
                case EXPIRED -> expiredCount++;
            }
        }

        long blockedOpMin = confirmedOpMin + heldOpMin + paymentPendingOpMin + maintenanceOpMin;
        long availableOpMin = Math.max(0L, scheduledOpMin - blockedOpMin);
        double utilization = scheduledOpMin > 0
                ? Math.round((confirmedOpMin * 10000.0) / scheduledOpMin) / 100.0
                : 0.0;

        CalendarSummaryResponse res = new CalendarSummaryResponse();
        res.setTenantId(tenantId);
        res.setVenueId(scope.venue().getId());
        res.setVenueTimezone(scope.venue().getTimezone());
        res.setFrom(OffsetDateTime.ofInstant(scope.from(), scope.zoneId()).toString());
        res.setTo(OffsetDateTime.ofInstant(scope.to(), scope.zoneId()).toString());
        res.setGroundCount(effectiveGrounds.size());

        res.setConfirmedCount(confirmedCount);
        res.setHeldCount(heldCount);
        res.setPaymentPendingCount(paymentPendingCount);
        res.setMaintenanceCount(maintenanceCount);
        res.setCancelledCount(cancelledCount);
        res.setExpiredCount(expiredCount);

        res.setScheduledOperatingMinutes(scheduledOpMin);
        res.setConfirmedOperatingMinutes(confirmedOpMin);
        res.setHeldOperatingMinutes(heldOpMin);
        res.setPaymentPendingOperatingMinutes(paymentPendingOpMin);
        res.setMaintenanceOperatingMinutes(maintenanceOpMin);
        res.setAvailableOperatingMinutes(availableOpMin);

        res.setConfirmedTotalMinutes(confirmedTotalMin);
        res.setHeldTotalMinutes(heldTotalMin);
        res.setMaintenanceTotalMinutes(maintenanceTotalMin);
        res.setUtilizationPercentage(utilization);
        return res;
    }

    private List<Ground> filterGroundsBySport(List<Ground> grounds, List<UUID> sportIds) {
        if (sportIds == null || sportIds.isEmpty()) {
            return grounds;
        }
        Set<UUID> sportSet = new HashSet<>(sportIds);
        return grounds.stream()
                .filter(g -> sportSet.contains(g.getSport().getId()))
                .toList();
    }

    private Map<UUID, List<InstantWindow>> buildOperatingWindowsPerGround(
            List<Ground> grounds,
            List<OperatingHours> allHours,
            Instant from,
            Instant to,
            ZoneId zoneId) {

        Map<Integer, List<OperatingHours>> venueDefaultByDow = new HashMap<>();
        Map<UUID, Map<Integer, List<OperatingHours>>> groundOverrideByDow = new HashMap<>();

        for (OperatingHours oh : allHours) {
            int dow = oh.getDayOfWeek();
            if (oh.getGround() == null) {
                venueDefaultByDow.computeIfAbsent(dow, k -> new ArrayList<>()).add(oh);
            } else {
                groundOverrideByDow
                        .computeIfAbsent(oh.getGround().getId(), k -> new HashMap<>())
                        .computeIfAbsent(dow, k -> new ArrayList<>())
                        .add(oh);
            }
        }

        LocalDate startDate = ZonedDateTime.ofInstant(from, zoneId).toLocalDate();
        LocalDate endDate = ZonedDateTime.ofInstant(to.minusNanos(1), zoneId).toLocalDate();

        Map<UUID, List<InstantWindow>> result = new HashMap<>();
        for (Ground ground : grounds) {
            List<InstantWindow> windows = new ArrayList<>();
            Map<Integer, List<OperatingHours>> groundOverrides =
                    groundOverrideByDow.getOrDefault(ground.getId(), Map.of());

            for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
                int dow = date.getDayOfWeek().getValue();
                List<OperatingHours> dayRules = groundOverrides.containsKey(dow)
                        ? groundOverrides.get(dow)
                        : venueDefaultByDow.getOrDefault(dow, List.of());

                for (OperatingHours oh : dayRules) {
                    if (oh.isClosed() || !oh.getOpenTime().isBefore(oh.getCloseTime())) {
                        continue;
                    }
                    Instant winStart = date.atTime(oh.getOpenTime()).atZone(zoneId).toInstant();
                    Instant winEnd = date.atTime(oh.getCloseTime()).atZone(zoneId).toInstant();

                    Instant clippedStart = winStart.isAfter(from) ? winStart : from;
                    Instant clippedEnd = winEnd.isBefore(to) ? winEnd : to;
                    if (clippedStart.isBefore(clippedEnd)) {
                        windows.add(new InstantWindow(clippedStart, clippedEnd));
                    }
                }
            }
            result.put(ground.getId(), windows);
        }
        return result;
    }

    private long intersectMinutes(Instant start, Instant end, List<InstantWindow> windows) {
        long minutes = 0;
        for (InstantWindow w : windows) {
            Instant s = start.isAfter(w.start()) ? start : w.start();
            Instant e = end.isBefore(w.end()) ? end : w.end();
            if (s.isBefore(e)) {
                minutes += Duration.between(s, e).toMinutes();
            }
        }
        return minutes;
    }
}
