import * as React from 'react'
import { Slot } from '@radix-ui/react-slot'
import { cva, type VariantProps } from 'class-variance-authority'

import { cn } from '@/lib/utils'

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-md font-semibold transition-colors disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-events-none [&_svg:not([class*='size-'])]:size-4 shrink-0 [&_svg]:shrink-0",
  {
    variants: {
      variant: {
        default: 'bg-primary text-primary-foreground hover:bg-primary/85',
        // The main action on a page, and anything destructive
        signal: 'bg-signal text-signal-ink hover:bg-[#b93005]',
        destructive: 'bg-signal text-signal-ink hover:bg-[#b93005]',
        outline: 'border-[1.5px] border-current/45 hover:bg-foreground/8',
        secondary: 'bg-secondary text-secondary-foreground hover:bg-foreground/15',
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
