const features = [
  {
    icon: '📅',
    title: 'Unified Calendar',
    description:
      'Every booking channel — walk-ins, phone, app, marketplace — feeds the same calendar. Zero double bookings, always.',
  },
  {
    icon: '⚡',
    title: 'Real-Time Availability',
    description:
      'Slots update instantly across all channels. What you see is what is actually available — no stale data.',
  },
  {
    icon: '💳',
    title: 'Instant Payments',
    description:
      'UPI, cards, net banking, and wallets. Automatic GST invoices sent the moment a booking is confirmed.',
  },
  {
    icon: '🏟️',
    title: 'Multi-Sport Support',
    description:
      'Football, cricket, badminton, basketball, volleyball — manage multiple grounds and sports in one dashboard.',
  },
  {
    icon: '👥',
    title: 'Open Games',
    description:
      'Players can join open game slots to fill a team. Venue owners fill partial bookings; players find games.',
  },
  {
    icon: '📊',
    title: 'Owner Analytics',
    description:
      'Revenue reports, occupancy rates, peak hours, cancellation trends — data-driven decisions for every venue.',
  },
];

/**
 * Product features grid section
 */
export default function FeaturesSection() {
  return (
    <section id="features" className="bg-gray-50 py-24">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
        <div className="text-center mb-16">
          <h2 className="text-3xl sm:text-4xl font-bold text-gray-900 mb-4">
            Everything a sports facility needs
          </h2>
          <p className="text-lg text-gray-600 max-w-2xl mx-auto">
            GrydFynd is built from the ground up for the Indian sports facility
            market — not a generic booking tool.
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-8">
          {features.map((feature) => (
            <div key={feature.title} className="card hover:shadow-md transition-shadow duration-200">
              <div className="text-3xl mb-4">{feature.icon}</div>
              <h3 className="text-lg font-semibold text-gray-900 mb-2">
                {feature.title}
              </h3>
              <p className="text-sm text-gray-600 leading-relaxed">
                {feature.description}
              </p>
            </div>
          ))}
        </div>
      </div>
    </section>
  );
}
