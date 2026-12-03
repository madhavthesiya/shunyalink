import type { Metadata } from 'next'
import { Archivo, IBM_Plex_Mono } from 'next/font/google'
import { Analytics } from '@vercel/analytics/next'
import './globals.css'
import { ThemeProvider } from '@/components/theme-provider'
import { Toaster } from '@/components/ui/sonner'
import { SITE_URL } from '@/lib/site'

// Archivo's width axis does the work of two typefaces: condensed titles, a very wide wordmark
const archivo = Archivo({ subsets: ['latin'], axes: ['wdth'], variable: '--font-archivo' })
const plexMono = IBM_Plex_Mono({ subsets: ['latin'], weight: ['400', '600'], variable: '--font-plex-mono', preload: false })

export const metadata: Metadata = {
  title: 'ShunyaLink',
  description: 'Short links that are checked for safety, and checked again every day.',
  icons: {
    icon: [
      { url: '/icon.svg', type: 'image/svg+xml' }, // follows the browser's light or dark theme
      { url: '/favicon.ico', sizes: '32x32' },
    ],
    apple: '/apple-icon.png',
  },
  metadataBase: new URL(SITE_URL),
  manifest: '/manifest.json',
  alternates: {
    canonical: '/',
  },
  openGraph: {
    title: 'ShunyaLink: short links, checked for safety',
    description: 'Short links that are checked for safety, and checked again every day.',
    url: SITE_URL,
    siteName: 'ShunyaLink',
    images: [
      {
        url: '/logo-social.png', 
        width: 1200,
        height: 630,
        alt: 'ShunyaLink: short links, checked for safety',
      },
    ],
    locale: 'en_US',
    type: 'website',
  },
  twitter: {
    card: 'summary_large_image',
    title: 'ShunyaLink',
    description: 'Short links that are checked for safety, and checked again every day.',
    images: ['/logo-social.png'],
  },
}

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode
}>) {
  return (
    <html lang="en" className={`${archivo.variable} ${plexMono.variable}`} suppressHydrationWarning>
      <body className="font-sans antialiased min-h-screen">
        <ThemeProvider attribute="class" defaultTheme="system" enableSystem disableTransitionOnChange>
          {children}
          <Toaster position="top-right" />
          <Analytics />
        </ThemeProvider>
      </body>
    </html>
  )
}
