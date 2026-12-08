'use client';

interface DateSelectorProps {
  date: Date;
  onChange: (d: Date) => void;
  minDate?: Date;
}

function addDays(d: Date, n: number): Date {
  const r = new Date(d);
  r.setDate(r.getDate() + n);
  r.setHours(0, 0, 0, 0);
  return r;
}

function toIsoDate(d: Date): string {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function formatDate(d: Date): string {
  return new Intl.DateTimeFormat('en-IN', {
    weekday: 'short',
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  }).format(d);
}

function formatQuickLabel(d: Date, offset: number): string {
  if (offset === 0) return 'Today';
  if (offset === 1) return 'Tomorrow';
  return new Intl.DateTimeFormat('en-IN', {
    weekday: 'short',
    day: '2-digit',
    month: 'short',
  }).format(d);
}

export function DateSelector({ date, onChange, minDate }: DateSelectorProps) {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const effective = minDate ? new Date(minDate) : today;
  effective.setHours(0, 0, 0, 0);

  const prev = addDays(date, -1);
  const canPrev = prev >= effective;
  const selectedIso = toIsoDate(date);
  const minIso = toIsoDate(effective);

  const quickDates = [0, 1, 2, 3, 4].map((offset) => {
    const d = addDays(today, offset);
    return { offset, date: d, iso: toIsoDate(d), label: formatQuickLabel(d, offset) };
  });

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-2">
        {quickDates.map((item) => {
          const active = item.iso === selectedIso;
          return (
            <button
              key={item.iso}
              type="button"
              onClick={() => onChange(item.date)}
              className={`px-3 py-1.5 rounded-xl text-xs font-semibold border transition-all duration-150 ${
                active
                  ? 'bg-brand-600 text-white border-brand-600 shadow-sm'
                  : 'bg-white text-slate-600 border-slate-200 hover:border-brand-300 hover:text-brand-700'
              }`}
            >
              {item.label}
            </button>
          );
        })}
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <button
          type="button"
          onClick={() => canPrev && onChange(prev)}
          disabled={!canPrev}
          className="rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-35 transition-colors"
        >
          ← Prev
        </button>
        <span className="min-w-[155px] text-center text-sm font-semibold text-slate-800">
          {formatDate(date)}
        </span>
        <button
          type="button"
          onClick={() => onChange(addDays(date, 1))}
          className="rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50 transition-colors"
        >
          Next →
        </button>
        <input
          type="date"
          aria-label="Pick booking date"
          min={minIso}
          value={selectedIso}
          onChange={(e) => {
            if (!e.target.value) return;
            const [y, m, d] = e.target.value.split('-').map(Number);
            if (y && m && d) {
              const chosen = new Date(y, m - 1, d);
              chosen.setHours(0, 0, 0, 0);
              if (chosen >= effective) onChange(chosen);
            }
          }}
          className="rounded-xl border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 focus:border-brand-500 focus:outline-none focus:ring-1 focus:ring-brand-500"
        />
      </div>
    </div>
  );
}
