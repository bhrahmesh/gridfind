'use client';

export function AvailabilityLegend() {
  const items = [
    { color: 'bg-green-200 border-green-400', label: 'Available' },
    { color: 'bg-red-200 border-red-400',     label: 'Booked' },
    { color: 'bg-yellow-200 border-yellow-400', label: 'No Pricing' },
    { color: 'bg-gray-200 border-gray-400',   label: 'Past / Closed' },
  ];

  return (
    <div className="flex flex-wrap gap-3">
      {items.map(({ color, label }) => (
        <div key={label} className="flex items-center gap-1.5">
          <span className={`inline-block h-4 w-4 rounded border-2 ${color}`} />
          <span className="text-xs text-gray-600">{label}</span>
        </div>
      ))}
    </div>
  );
}
