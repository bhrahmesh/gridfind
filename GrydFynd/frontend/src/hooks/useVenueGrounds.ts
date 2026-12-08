'use client';

import { useEffect, useMemo, useState } from 'react';
import { fetchVenueGrounds } from '@/lib/api/grounds';
import type { CalendarGround, CalendarResponse } from '@/types/calendar';
import type { Ground } from '@/types/venue';

function mapVenueGroundToCalendarGround(g: Ground): CalendarGround {
  return {
    groundId: g.id,
    name: g.name,
    sportId: g.sport.id,
    sportName: g.sport.name,
    sportCode: g.sport.code,
    sportIcon: g.sport.icon,
    groundType: g.groundType,
    groundStatus: g.groundStatus,
    slotDurationMinutes: 60,
    capacity: g.capacity,
  };
}

interface UseVenueGroundsOptions {
  venueId: string;
  isAuthenticated: boolean;
  calendar: CalendarResponse | null;
  hasGroundOrSportFilter: boolean;
}

/**
 * Provides the authoritative unfiltered ground list for the active venue so
 * filter dropdowns and Maintenance / Assisted Booking modals stay populated
 * even while calendar views are filtered by a subset of grounds/sports or
 * while a calendar range fetch is still in flight.
 */
export function useVenueGrounds({
  venueId,
  isAuthenticated,
  calendar,
  hasGroundOrSportFilter,
}: UseVenueGroundsOptions) {
  const [fetchedByVenue, setFetchedByVenue] = useState<{
    venueId: string;
    grounds: CalendarGround[];
  } | null>(null);
  const [unfilteredCalendarByVenue, setUnfilteredCalendarByVenue] = useState<{
    venueId: string;
    grounds: CalendarGround[];
  } | null>(null);
  const [isLoadingGrounds, setIsLoadingGrounds] = useState(false);

  useEffect(() => {
    if (!isAuthenticated || !venueId) {
      setFetchedByVenue(null);
      setIsLoadingGrounds(false);
      return;
    }

    let cancelled = false;
    setIsLoadingGrounds(true);

    fetchVenueGrounds(venueId).then((res) => {
      if (cancelled) return;
      if (res.ok && res.data) {
        setFetchedByVenue({
          venueId,
          grounds: res.data.map(mapVenueGroundToCalendarGround),
        });
      } else {
        setFetchedByVenue({ venueId, grounds: [] });
      }
      setIsLoadingGrounds(false);
    });

    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, venueId]);

  useEffect(() => {
    if (
      calendar &&
      venueId &&
      calendar.venueId === venueId &&
      !hasGroundOrSportFilter
    ) {
      setUnfilteredCalendarByVenue({
        venueId,
        grounds: calendar.grounds,
      });
    }
  }, [calendar, venueId, hasGroundOrSportFilter]);

  const grounds = useMemo(() => {
    if (!venueId) return [];
    // Prefer unfiltered calendar.grounds when available for this venue because
    // it preserves GROUND_STAFF assigned-ground restrictions and slot durations.
    if (unfilteredCalendarByVenue?.venueId === venueId) {
      return unfilteredCalendarByVenue.grounds;
    }
    if (fetchedByVenue?.venueId === venueId) {
      return fetchedByVenue.grounds;
    }
    if (calendar?.venueId === venueId) {
      return calendar.grounds;
    }
    return [];
  }, [venueId, unfilteredCalendarByVenue, fetchedByVenue, calendar]);

  const loading =
    Boolean(venueId) &&
    grounds.length === 0 &&
    (isLoadingGrounds ||
      (fetchedByVenue !== null && fetchedByVenue.venueId !== venueId));

  return {
    venueGrounds: grounds,
    isLoadingGrounds: loading,
  };
}
