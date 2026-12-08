'use client';

import React from 'react';

interface SearchBarProps {
  q: string;
  city: string;
  sport: string;
  cities: string[];
  sports: string[];
  onQChange: (v: string) => void;
  onCityChange: (v: string) => void;
  onSportChange: (v: string) => void;
  onSearch: () => void;
}

export default function SearchBar({
  q, city, sport, cities, sports,
  onQChange, onCityChange, onSportChange, onSearch,
}: SearchBarProps) {
  return (
    <div className="flex flex-col sm:flex-row gap-2 w-full">
      <input
        type="text"
        placeholder="Search venues, sports..."
        value={q}
        onChange={e => onQChange(e.target.value)}
        onKeyDown={e => e.key === 'Enter' && onSearch()}
        className="flex-1 px-4 py-2.5 rounded-xl border border-gray-300 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm"
      />
      <select
        value={city}
        onChange={e => onCityChange(e.target.value)}
        className="px-4 py-2.5 rounded-xl border border-gray-300 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm bg-white min-w-[140px]"
      >
        <option value="">All Cities</option>
        {cities.map(c => (
          <option key={c} value={c}>{c}</option>
        ))}
      </select>
      <select
        value={sport}
        onChange={e => onSportChange(e.target.value)}
        className="px-4 py-2.5 rounded-xl border border-gray-300 focus:outline-none focus:ring-2 focus:ring-brand-500 text-sm bg-white min-w-[140px]"
      >
        <option value="">All Sports</option>
        {sports.map(s => (
          <option key={s} value={s}>{s}</option>
        ))}
      </select>
      <button
        onClick={onSearch}
        className="btn-primary px-6 py-2.5 rounded-xl text-sm font-semibold whitespace-nowrap"
      >
        Search
      </button>
    </div>
  );
}
