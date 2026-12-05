import type { Metadata } from 'next'
import { Anek_Latin } from 'next/font/google'
import { Analytics } from '@vercel/analytics/next'
import './globals.css'
import { ThemeProvider } from '@/components/theme-provider'
import { SITE_URL } from '@/lib/site'

const anek = Anek_Latin({ subsets: ['latin'], variable: '--font-anek' })

const DESCRIPTION = 'Keep your links in one place, see how they are used, and stop the ones that turn dangerous.'

export const metadata: Metadata = {
  title: 'ShunyaLink: link management and security',
  description: DESCRIPTION,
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
    title: 'ShunyaLink: link management and security',
    description: DESCRIPTION,
    url: SITE_URL,
    siteName: 'ShunyaLink',
    images: [
      {
        url: '/logo-social.png', 
        width: 1200,
        height: 630,
        alt: 'ShunyaLink: every link you share, under control',
      },
    ],
    locale: 'en_US',
    type: 'website',
  },
  twitter: {
    card: 'summary_large_image',
    title: 'ShunyaLink: link management and security',
    description: DESCRIPTION,
    images: ['/logo-social.png'],
  },
}

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode
}>) {
  return (
    <html lang="en" className={`${anek.variable} scroll-smooth`} data-scroll-behavior="smooth" suppressHydrationWarning>
      <body className="font-sans antialiased min-h-screen">
        <ThemeProvider attribute="class" defaultTheme="system" enableSystem disableTransitionOnChange>
          {children}
          {/* No Toaster here: only the dashboard and the home page's demo show toasts, so only they load it */}
          <Analytics />
        </ThemeProvider>
      </body>
    </html>
  )
}
