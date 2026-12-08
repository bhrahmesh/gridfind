'use client';

import React, { Suspense, useEffect, useState, useCallback, useRef } from 'react';
import { useRouter, useSearchParams } from 'next/navigation';
import {
  searchVenues,
  fetchDiscoverySports,
  fetchDiscoveryCities,
  fetchDiscoveryAmenities,
  VenueSummaryDto,
  SportDto,
  AmenityDto,
  SortMode,
} from '@/lib/api/discovery';
import VenueCard from '@/components/marketplace/VenueCard';
import FilterSidebar from '@/components/marketplace/FilterSidebar';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';

function VenueSkeleton() {
  return (
    <div className="bg-gray-100 rounded-2xl animate-pulse overflow-hidden">
      <div className="h-48 bg-gray-200" />
      <div className="p-4 space-y-2">
        <div className="h-4 bg-gray-200 rounded w-3/4" />
        <div className="h-3 bg-gray-200 rounded w-1/2" />
        <div className="h-3 bg-gray-200 rounded w-1/3" />
      </div>
    </div>
  );
}

function SearchPageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();

  // Filter state from URL
  const [q, setQ] = useState(searchParams.get('q') || '');
  const [city, setCity] = useState(searchParams.get('city') || '');
  const [sport, setSport] = useState(searchParams.get('sport') || '');
  const [maxPricePaise, setMaxPricePaise] = useState(searchParams.get('maxPricePaise') || '');
  const [selectedAmenityIds, setSelectedAmenityIds] = useState<string[]>(
    searchParams.getAll('amenityIds')
  );
  const [date, setDate] = useState(searchParams.get('date') || '');
  const [startTime, setStartTime] = useState(searchParams.get('startTime') || '');
  const [endTime, setEndTime] = useState(searchParams.get('endTime') || '');
  const [latitude, setLatitude] = useState<number | undefined>(() => {
    const v = searchParams.get('latitude');
    if (!v) return undefined;
    const n = parseFloat(v);
    return Number.isFinite(n) ? n : undefined;
  });
  const [longitude, setLongitude] = useState<number | undefined>(() => {
    const v = searchParams.get('longitude');
    if (!v) return undefined;
    const n = parseFloat(v);
    return Number.isFinite(n) ? n : undefined;
  });
  const [radiusKm, setRadiusKm] = useState(searchParams.get('radiusKm') || '25');
  const [locationError, setLocationError] = useState('');
  const [sort, setSort] = useState<SortMode>(
    (searchParams.get('sort') as SortMode) || 'RELEVANCE'
  );
  const [page, setPage] = useState(() => {
    const p = parseInt(searchParams.get('page') || '0', 10);
    return Number.isFinite(p) && p >= 0 ? p : 0;
  });

  // Results state
  const [venues, setVenues] = useState<VenueSummaryDto[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [searchMode, setSearchMode] = useState<'GENERAL' | 'AVAILABILITY_AWARE'>('GENERAL');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Catalogs
  const [sports, setSports] = useState<SportDto[]>([]);
  const [cities, setCities] = useState<string[]>([]);
  const [amenities, setAmenities] = useState<AmenityDto[]>([]);

  const debounceRef = useRef<ReturnType<typeof setTimeout>>();

  useEffect(() => {
    Promise.allSettled([
      fetchDiscoverySports(),
      fetchDiscoveryCities(),
      fetchDiscoveryAmenities(),
    ]).then(([s, c, a]) => {
      if (s.status === 'fulfilled') setSports(s.value);
      if (c.status === 'fulfilled') setCities(c.value);
      if (a.status === 'fulfilled') setAmenities(a.value);
    });
  }, []);

  const hasLocation = latitude !== undefined && longitude !== undefined;
  const hasFullAvailabilityWindow = Boolean(date && startTime && endTime);

  const doSearch = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const parsedMaxPrice = maxPricePaise ? parseInt(maxPricePaise, 10) : undefined;
      const parsedRadius = hasLocation ? parseFloat(radiusKm) : undefined;
      const result = await searchVenues({
        q: q || undefined,
        city: city || undefined,
        sport: sport || undefined,
        maxPricePaise: parsedMaxPrice !== undefined && Number.isFinite(parsedMaxPrice) ? parsedMaxPrice : undefined,
        amenityIds: selectedAmenityIds.length > 0 ? selectedAmenityIds : undefined,
        date: hasFullAvailabilityWindow ? date : undefined,
        startTime: hasFullAvailabilityWindow ? startTime : undefined,
        endTime: hasFullAvailabilityWindow ? endTime : undefined,
        latitude,
        longitude,
        radiusKm: parsedRadius !== undefined && Number.isFinite(parsedRadius) ? parsedRadius : undefined,
        sort,
        page,
        size: 12,
      });
      setVenues(result.venues);
      setTotalElements(result.totalElements);
      setTotalPages(result.totalPages);
      setSearchMode(result.searchMode);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to load venues. Please try again.');
    } finally {
      setLoading(false);
    }
  }, [
    q, city, sport, maxPricePaise, selectedAmenityIds,
    date, startTime, endTime, hasFullAvailabilityWindow,
    latitude, longitude, hasLocation, radiusKm, sort, page,
  ]);

  useEffect(() => {
    if (debounceRef.current) clearTimeout(debounceRef.current);
    debounceRef.current = setTimeout(() => doSearch(), q ? 300 : 0);
    return () => { if (debounceRef.current) clearTimeout(debounceRef.current); };
  }, [doSearch, q]);

  const handleToggleAmenity = (id: string) => {
    setSelectedAmenityIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
    setPage(0);
  };

  const handleRequestLocation = () => {
    setLocationError('');
    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      setLocationError('Geolocation is not supported by your browser.');
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLatitude(Number(pos.coords.latitude.toFixed(6)));
        setLongitude(Number(pos.coords.longitude.toFixed(6)));
        setSort('DISTANCE_ASC');
        setPage(0);
      },
      () => {
        setLocationError('Unable to retrieve your location. Please check browser permissions.');
      },
      { timeout: 10000 }
    );
  };

  const handleClearLocation = () => {
    setLatitude(undefined);
    setLongitude(undefined);
    if (sort === 'DISTANCE_ASC') setSort('RELEVANCE');
    setPage(0);
  };

  const handleReset = () => {
    setQ('');
    setCity('');
    setSport('');
    setMaxPricePaise('');
    setSelectedAmenityIds([]);
    setDate('');
    setStartTime('');
    setEndTime('');
    setLatitude(undefined);
    setLongitude(undefined);
    setRadiusKm('25');
    setLocationError('');
    setSort('RELEVANCE');
    setPage(0);
    router.push('/search');
  };

  const sportNames = sports.map((s) => s.name);

  return (
    <div className="flex flex-col min-h-screen bg-slate-50">
      <Header />
      <main className="flex-1 max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 w-full animate-fade-up">
        <div className="mb-6">
          <h1 className="text-2xl sm:text-3xl font-bold text-slate-900">Find Venues</h1>
          <p className="text-sm text-slate-500 mt-1">
            Search verified turfs, indoor arenas, and sports grounds with real-time slot availability.
          </p>
        </div>
        <div className="mb-6 flex gap-3">
          <input
            type="text"
            placeholder="Search venues, sports, locations..."
            value={q}
            onChange={(e) => { setQ(e.target.value); setPage(0); }}
            className="flex-1 px-4 py-3 rounded-xl border border-slate-200 bg-white shadow-sm focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm text-slate-900 placeholder:text-slate-400 transition-shadow"
          />
        </div>

        <div className="flex flex-col md:flex-row gap-6">
          <FilterSidebar
            city={city}
            sport={sport}
            maxPricePaise={maxPricePaise}
            selectedAmenityIds={selectedAmenityIds}
            date={date}
            startTime={startTime}
            endTime={endTime}
            hasLocation={hasLocation}
            radiusKm={radiusKm}
            locationError={locationError}
            sort={sort}
            cities={cities}
            sports={sportNames}
            amenities={amenities}
            onCityChange={(v) => { setCity(v); setPage(0); }}
            onSportChange={(v) => { setSport(v); setPage(0); }}
            onMaxPriceChange={(v) => { setMaxPricePaise(v); setPage(0); }}
            onToggleAmenity={handleToggleAmenity}
            onDateChange={(v) => { setDate(v); setPage(0); }}
            onStartTimeChange={(v) => { setStartTime(v); setPage(0); }}
            onEndTimeChange={(v) => { setEndTime(v); setPage(0); }}
            onRequestLocation={handleRequestLocation}
            onClearLocation={handleClearLocation}
            onRadiusChange={(v) => { setRadiusKm(v); setPage(0); }}
            onSortChange={(v) => { setSort(v); setPage(0); }}
            onReset={handleReset}
          />

          <div className="flex-1 min-w-0">
            {!loading && (
              <div className="flex items-center justify-between mb-4">
                <p className="text-sm text-gray-500">
                  {totalElements === 0
                    ? 'No venues found'
                    : `${totalElements} venue${totalElements !== 1 ? 's' : ''} found`}
                </p>
                {searchMode === 'AVAILABILITY_AWARE' && (
                  <span className="text-xs font-medium bg-emerald-50 text-emerald-700 border border-emerald-200 px-2.5 py-1 rounded-full">
                    Live availability filtered ({date} {startTime}–{endTime})
                  </span>
                )}
              </div>
            )}

            {error && (
              <div className="bg-red-50 border border-red-200 text-red-700 rounded-xl p-4 mb-4 text-sm">
                {error}
              </div>
            )}

            {loading ? (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6">
                {[...Array(6)].map((_, i) => <VenueSkeleton key={i} />)}
              </div>
            ) : venues.length === 0 ? (
              <div className="text-center py-20">
                <span className="text-5xl">🔍</span>
                <p className="mt-4 font-medium text-gray-500">No venues match your filters</p>
                <p className="text-sm text-gray-400 mt-1">Try broadening your search or clearing filters</p>
                <button
                  type="button"
                  onClick={handleReset}
                  className="mt-4 btn-secondary text-sm px-6 py-2"
                >
                  Clear filters
                </button>
              </div>
            ) : (
              <>
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6">
                  {venues.map((v) => <VenueCard key={v.venueId} venue={v} />)}
                </div>

                {totalPages > 1 && (
                  <div className="flex justify-center gap-2 mt-8">
                    <button
                      type="button"
                      disabled={page === 0}
                      onClick={() => setPage(page - 1)}
                      className="px-4 py-2 rounded-lg border border-gray-200 text-sm disabled:opacity-40 hover:bg-gray-50"
                    >
                      ← Previous
                    </button>
                    <span className="px-4 py-2 text-sm text-gray-600">
                      Page {page + 1} of {totalPages}
                    </span>
                    <button
                      type="button"
                      disabled={page >= totalPages - 1}
                      onClick={() => setPage(page + 1)}
                      className="px-4 py-2 rounded-lg border border-gray-200 text-sm disabled:opacity-40 hover:bg-gray-50"
                    >
                      Next →
                    </button>
                  </div>
                )}
              </>
            )}
          </div>
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function SearchPage() {
  return (
    <Suspense fallback={<div className="min-h-screen flex items-center justify-center text-gray-500">Loading search...</div>}>
      <SearchPageContent />
    </Suspense>
  );
}
