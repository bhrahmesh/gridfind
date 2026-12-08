'use client';

import React from 'react';
import { AmenityDto, SortMode } from '@/lib/api/discovery';

interface FilterSidebarProps {
  city: string;
  sport: string;
  maxPricePaise: string;
  selectedAmenityIds: string[];
  date: string;
  startTime: string;
  endTime: string;
  hasLocation: boolean;
  radiusKm: string;
  locationError: string;
  sort: SortMode;
  cities: string[];
  sports: string[];
  amenities: AmenityDto[];
  onCityChange: (v: string) => void;
  onSportChange: (v: string) => void;
  onMaxPriceChange: (v: string) => void;
  onToggleAmenity: (id: string) => void;
  onDateChange: (v: string) => void;
  onStartTimeChange: (v: string) => void;
  onEndTimeChange: (v: string) => void;
  onRequestLocation: () => void;
  onClearLocation: () => void;
  onRadiusChange: (v: string) => void;
  onSortChange: (v: SortMode) => void;
  onReset: () => void;
}

const PRICE_OPTIONS = [
  { label: 'Any price', value: '' },
  { label: 'Under ₹500/hr', value: '50000' },
  { label: 'Under ₹1,000/hr', value: '100000' },
  { label: 'Under ₹1,500/hr', value: '150000' },
  { label: 'Under ₹2,000/hr', value: '200000' },
];

export default function FilterSidebar({
  city,
  sport,
  maxPricePaise,
  selectedAmenityIds,
  date,
  startTime,
  endTime,
  hasLocation,
  radiusKm,
  locationError,
  sort,
  cities,
  sports,
  amenities,
  onCityChange,
  onSportChange,
  onMaxPriceChange,
  onToggleAmenity,
  onDateChange,
  onStartTimeChange,
  onEndTimeChange,
  onRequestLocation,
  onClearLocation,
  onRadiusChange,
  onSortChange,
  onReset,
}: FilterSidebarProps) {
  return (
    <aside className="w-full md:w-72 flex-shrink-0">
      <div className="bg-white rounded-2xl border border-gray-200 p-4 space-y-5 md:sticky md:top-20">
        <div className="flex items-center justify-between">
          <h3 className="font-semibold text-gray-900 text-sm">Filters</h3>
          <button
            type="button"
            onClick={onReset}
            className="text-xs text-brand-600 hover:text-brand-700 font-medium"
          >
            Reset all
          </button>
        </div>

        {/* Sort */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1.5">Sort by</label>
          <select
            value={sort}
            onChange={(e) => onSortChange(e.target.value as SortMode)}
            className="w-full px-3 py-2 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm bg-white"
          >
            <option value="RELEVANCE">Relevance</option>
            <option value="PRICE_ASC">Price: Low to High</option>
            <option value="PRICE_DESC">Price: High to Low</option>
            <option value="NAME_ASC">Name: A to Z</option>
            {hasLocation && <option value="DISTANCE_ASC">Distance: Nearest First</option>}
          </select>
        </div>

        {/* Location / Proximity */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1.5">Nearby (GPS)</label>
          {hasLocation ? (
            <div className="space-y-2">
              <div className="flex items-center justify-between bg-brand-50 border border-brand-200 rounded-lg px-2.5 py-1.5 text-xs text-brand-700">
                <span>📍 Location active</span>
                <button
                  type="button"
                  onClick={onClearLocation}
                  className="font-semibold hover:underline"
                >
                  Clear
                </button>
              </div>
              <select
                value={radiusKm}
                onChange={(e) => onRadiusChange(e.target.value)}
                className="w-full px-3 py-2 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm bg-white"
              >
                <option value="5">Within 5 km</option>
                <option value="10">Within 10 km</option>
                <option value="25">Within 25 km</option>
                <option value="50">Within 50 km</option>
              </select>
            </div>
          ) : (
            <button
              type="button"
              onClick={onRequestLocation}
              className="w-full px-3 py-2 rounded-lg border border-gray-200 text-xs font-medium text-gray-700 hover:bg-gray-50 flex items-center justify-center gap-1.5"
            >
              <span>📍</span> Use my current location
            </button>
          )}
          {locationError && (
            <p className="text-[11px] text-red-600 mt-1">{locationError}</p>
          )}
        </div>

        {/* Availability Date & Time */}
        <div className="space-y-2">
          <label className="block text-xs font-medium text-gray-600">Availability Window</label>
          <input
            type="date"
            value={date}
            onChange={(e) => onDateChange(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-xs bg-white"
          />
          <div className="grid grid-cols-2 gap-2">
            <div>
              <span className="block text-[10px] text-gray-400 mb-0.5">Start</span>
              <input
                type="time"
                value={startTime}
                onChange={(e) => onStartTimeChange(e.target.value)}
                className="w-full px-2 py-1.5 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-xs bg-white"
              />
            </div>
            <div>
              <span className="block text-[10px] text-gray-400 mb-0.5">End</span>
              <input
                type="time"
                value={endTime}
                onChange={(e) => onEndTimeChange(e.target.value)}
                className="w-full px-2 py-1.5 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-xs bg-white"
              />
            </div>
          </div>
          {(date || startTime || endTime) && !(date && startTime && endTime) && (
            <p className="text-[11px] text-amber-600">Select date, start and end time to filter by availability.</p>
          )}
        </div>

        {/* City */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1.5">City</label>
          <select
            value={city}
            onChange={(e) => onCityChange(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm bg-white"
          >
            <option value="">All Cities</option>
            {cities.map((c) => <option key={c} value={c}>{c}</option>)}
          </select>
        </div>

        {/* Sport */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1.5">Sport</label>
          <div className="space-y-1.5 max-h-40 overflow-y-auto pr-1">
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="radio"
                name="sport"
                value=""
                checked={sport === ''}
                onChange={() => onSportChange('')}
                className="text-brand-600"
              />
              <span className="text-sm text-gray-700">All Sports</span>
            </label>
            {sports.map((s) => (
              <label key={s} className="flex items-center gap-2 cursor-pointer">
                <input
                  type="radio"
                  name="sport"
                  value={s}
                  checked={sport === s}
                  onChange={() => onSportChange(s)}
                  className="text-brand-600"
                />
                <span className="text-sm text-gray-700">{s}</span>
              </label>
            ))}
          </div>
        </div>

        {/* Price */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1.5">Max Price</label>
          <select
            value={maxPricePaise}
            onChange={(e) => onMaxPriceChange(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm bg-white"
          >
            {PRICE_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>{o.label}</option>
            ))}
          </select>
        </div>

        {/* Amenities (AND semantics) */}
        {amenities.length > 0 && (
          <div>
            <label className="block text-xs font-medium text-gray-600 mb-1.5">
              Amenities <span className="text-[10px] text-gray-400">(must match all)</span>
            </label>
            <div className="space-y-1.5 max-h-44 overflow-y-auto pr-1">
              {amenities.map((am) => (
                <label key={am.id} className="flex items-center gap-2 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={selectedAmenityIds.includes(am.id)}
                    onChange={() => onToggleAmenity(am.id)}
                    className="rounded text-brand-600"
                  />
                  <span className="text-sm text-gray-700">{am.name}</span>
                </label>
              ))}
            </div>
          </div>
        )}
      </div>
    </aside>
  );
}
