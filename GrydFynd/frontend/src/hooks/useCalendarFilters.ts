'use client';

import { useState, useCallback, useMemo } from 'react';
import type {
  CalendarEventSource,
  CalendarReservationStatus,
  CalendarViewMode,
} from '@/types/calendar';
import {
  addDaysToDateStr,
  getMondayOfWeek,
  getMonthStart,
  getNextMonthStart,
  getTodayDateStr,
  toVenueIsoStartOfDay,
} from '@/lib/calendar/timezone';

export function useCalendarFilters(initialTimezone = 'Asia/Kolkata') {
  const [viewMode, setViewMode] = useState<CalendarViewMode>('day');
  const [anchorDate, setAnchorDate] = useState<string>(() =>
    getTodayDateStr(initialTimezone)
  );
  const [selectedGroundIds, setSelectedGroundIds] = useState<string[]>([]);
  const [selectedSportIds, setSelectedSportIds] = useState<string[]>([]);
  const [selectedStatuses, setSelectedStatuses] = useState<CalendarReservationStatus[]>([]);
  const [selectedSources, setSelectedSources] = useState<CalendarEventSource[]>([]);

  const computeRange = useCallback(
    (timeZone: string) => {
      if (viewMode === 'day') {
        const fromDate = anchorDate;
        const toDate = addDaysToDateStr(anchorDate, 1);
        return {
          fromDate,
          toDate,
          fromIso: toVenueIsoStartOfDay(fromDate, timeZone),
          toIso: toVenueIsoStartOfDay(toDate, timeZone),
        };
      }
      if (viewMode === 'week') {
        const fromDate = getMondayOfWeek(anchorDate);
        const toDate = addDaysToDateStr(fromDate, 7);
        return {
          fromDate,
          toDate,
          fromIso: toVenueIsoStartOfDay(fromDate, timeZone),
          toIso: toVenueIsoStartOfDay(toDate, timeZone),
        };
      }
      const fromDate = getMonthStart(anchorDate);
      const toDate = getNextMonthStart(anchorDate);
      return {
        fromDate,
        toDate,
        fromIso: toVenueIsoStartOfDay(fromDate, timeZone),
        toIso: toVenueIsoStartOfDay(toDate, timeZone),
      };
    },
    [viewMode, anchorDate]
  );

  const goPrevious = useCallback(() => {
    setAnchorDate((prev) => {
      if (viewMode === 'day') return addDaysToDateStr(prev, -1);
      if (viewMode === 'week') return addDaysToDateStr(prev, -7);
      const [y, m] = prev.split('-').map(Number);
      const d = new Date(Date.UTC(y, m - 2, 1));
      return d.toISOString().slice(0, 10);
    });
  }, [viewMode]);

  const goNext = useCallback(() => {
    setAnchorDate((prev) => {
      if (viewMode === 'day') return addDaysToDateStr(prev, 1);
      if (viewMode === 'week') return addDaysToDateStr(prev, 7);
      const [y, m] = prev.split('-').map(Number);
      const d = new Date(Date.UTC(y, m, 1));
      return d.toISOString().slice(0, 10);
    });
  }, [viewMode]);

  const goToday = useCallback((timeZone: string) => {
    setAnchorDate(getTodayDateStr(timeZone));
  }, []);

  const toggleStatus = useCallback((status: CalendarReservationStatus) => {
    setSelectedStatuses((prev) =>
      prev.includes(status) ? prev.filter((s) => s !== status) : [...prev, status]
    );
  }, []);

  const toggleSource = useCallback((source: CalendarEventSource) => {
    setSelectedSources((prev) =>
      prev.includes(source) ? prev.filter((s) => s !== source) : [...prev, source]
    );
  }, []);

  const clearFilters = useCallback(() => {
    setSelectedGroundIds([]);
    setSelectedSportIds([]);
    setSelectedStatuses([]);
    setSelectedSources([]);
  }, []);

  const hasActiveFilters = useMemo(
    () =>
      selectedGroundIds.length > 0 ||
      selectedSportIds.length > 0 ||
      selectedStatuses.length > 0 ||
      selectedSources.length > 0,
    [selectedGroundIds, selectedSportIds, selectedStatuses, selectedSources]
  );

  return {
    viewMode,
    setViewMode,
    anchorDate,
    setAnchorDate,
    selectedGroundIds,
    setSelectedGroundIds,
    selectedSportIds,
    setSelectedSportIds,
    selectedStatuses,
    toggleStatus,
    selectedSources,
    toggleSource,
    clearFilters,
    hasActiveFilters,
    computeRange,
    goPrevious,
    goNext,
    goToday,
  };
}
