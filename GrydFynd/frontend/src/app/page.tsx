import React from 'react';
import Link from 'next/link';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import MarketplaceHomepage from '@/components/marketplace/MarketplaceHomepage';

export const metadata = {
  title: 'GrydFynd — Book Sports Venues Instantly',
  description: 'Discover and book sports facilities near you. Football turfs, cricket nets, badminton courts and more.',
};

export default function HomePage() {
  return (
    <div className="flex flex-col min-h-screen">
      <Header />
      <main className="flex-1">
        <MarketplaceHomepage />
      </main>
      <Footer />
    </div>
  );
}
