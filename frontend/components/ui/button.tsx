import * as React from 'react'
import { Slot } from '@radix-ui/react-slot'
import { cva, type VariantProps } from 'class-variance-authority'

import { cn } from '@/lib/utils'

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap font-semibold disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-events-none [&_svg:not([class*='size-'])]:size-4 shrink-0 [&_svg]:shrink-0",
  {
    variants: {
      variant: {
        default: 'border-2 border-primary bg-primary text-primary-foreground hover:bg-background hover:text-foreground',
        // The one loud action on a page, and anything destructive: ink on the signal colour
        signal: 'border-2 border-primary bg-signal text-signal-ink hover:bg-primary hover:text-primary-foreground',
        destructive: 'border-2 border-primary bg-signal text-signal-ink hover:bg-primary hover:text-primary-foreground',
        outline: 'border-2 border-primary bg-background hover:bg-primary hover:text-primary-foreground',
        secondary: 'bg-secondary text-secondary-foreground hover:bg-primary hover:text-primary-foreground',
        ghost: 'hover:bg-accent hover:text-accent-foreground',
        link: 'underline underline-offset-4',
      },
      size: {
        default: 'h-11 px-5',
        sm: 'h-9 gap-1.5 px-3 text-sm',
        lg: 'h-12 px-6',
        icon: 'size-11',
        'icon-sm': 'size-9',
        'icon-lg': 'size-12',
      },
    },
    defaultVariants: {
      variant: 'default',
      size: 'default',
    },
  },
)

function Button({
  className,
  variant,
  size,
  asChild = false,
  ...props
}: React.ComponentProps<'button'> &
  VariantProps<typeof buttonVariants> & {
    asChild?: boolean
  }) {
  const Comp = asChild ? Slot : 'button'

  return (
    <Comp
      data-slot="button"
      className={cn(buttonVariants({ variant, size, className }))}
      {...props}
    />
  )
}

export { Button, buttonVariants }
