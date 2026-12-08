/** @type {import('next').NextConfig} */
const nextConfig = {
  // Strict mode catches issues early during development
  reactStrictMode: true,

  // Environment variables exposed to the browser must be prefixed with NEXT_PUBLIC_
  // Backend URL is configured via .env.local
  env: {
    NEXT_PUBLIC_API_BASE_URL: process.env.NEXT_PUBLIC_API_BASE_URL || 'http://localhost:8080',
  },
};

module.exports = nextConfig;
