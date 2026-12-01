import { useState } from 'react'
import { fireEvent, render, renderHook, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import {
  Avatar,
  AvatarBadge,
  AvatarFallback,
  AvatarGroup,
  AvatarGroupCount,
  AvatarImage,
} from '@/components/ui/avatar'
import { Calendar, CalendarDayButton } from '@/components/ui/calendar'
import {
  Card,
  CardAction,
  CardContent,
  CardDescription,
  CardFooter,
  CardHeader,
  CardTitle,
} from '@/components/ui/card'
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuPortal,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuSeparator,
  DropdownMenuShortcut,
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import {
  Popover,
  PopoverAnchor,
  PopoverContent,
  PopoverDescription,
  PopoverHeader,
  PopoverTitle,
  PopoverTrigger,
} from '@/components/ui/popover'
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectLabel,
  SelectScrollDownButton,
  SelectScrollUpButton,
  SelectSeparator,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import {
  Sheet,
  SheetClose,
  SheetContent,
  SheetDescription,
  SheetFooter,
  SheetHeader,
  SheetTitle,
  SheetTrigger,
} from '@/components/ui/sheet'
import {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupAction,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarInput,
  SidebarInset,
  SidebarMenu,
  SidebarMenuAction,
  SidebarMenuBadge,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarMenuSkeleton,
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
  SidebarProvider,
  SidebarRail,
  SidebarSeparator,
  SidebarTrigger,
  useSidebar,
} from '@/components/ui/sidebar'
import {
  Table,
  TableBody,
  TableCaption,
  TableCell,
  TableFooter,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { TooltipProvider } from '@/components/ui/tooltip'

describe('UI primitives coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('renders Alert, Card, Avatar, and Table subcomponents', () => {
    render(
      <div>
        <Alert variant="destructive">
          <AlertTitle>Alert Title</AlertTitle>
          <AlertDescription>Alert Desc</AlertDescription>
          <AlertAction>Act</AlertAction>
        </Alert>
        <Badge asChild>
          <span>BadgeChild</span>
        </Badge>

        <Card size="sm">
          <CardHeader>
            <CardTitle>Card Title</CardTitle>
            <CardDescription>Card Desc</CardDescription>
            <CardAction>Action</CardAction>
          </CardHeader>
          <CardContent>Body</CardContent>
          <CardFooter>Footer</CardFooter>
        </Card>

        <AvatarGroup>
          <Avatar size="lg">
            <AvatarImage src="https://example.com/a.png" alt="A" />
            <AvatarFallback>AA</AvatarFallback>
            <AvatarBadge>1</AvatarBadge>
          </Avatar>
          <Avatar size="sm">
            <AvatarFallback>BB</AvatarFallback>
          </Avatar>
          <AvatarGroupCount>+2</AvatarGroupCount>
        </AvatarGroup>

        <Table>
          <TableCaption>Caption</TableCaption>
          <TableHeader>
            <TableRow>
              <TableHead>H</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            <TableRow>
              <TableCell>C</TableCell>
            </TableRow>
          </TableBody>
          <TableFooter>
            <TableRow>
              <TableCell>F</TableCell>
            </TableRow>
          </TableFooter>
        </Table>
      </div>,
    )

    expect(screen.getByText('Act')).toBeInTheDocument()
    expect(screen.getByText('Card Desc')).toBeInTheDocument()
    expect(screen.getByText('Action')).toBeInTheDocument()
    expect(screen.getByText('Footer')).toBeInTheDocument()
    expect(screen.getByText('+2')).toBeInTheDocument()
    expect(screen.getByText('Caption')).toBeInTheDocument()
    expect(screen.getByText('F')).toBeInTheDocument()
  })

  it('renders Dialog, Popover, and Sheet with all optional props', () => {
    render(
      <div>
        <Dialog open>
          <DialogContent>No flags</DialogContent>
        </Dialog>

        <Dialog open>
          <DialogTrigger>Open Dialog</DialogTrigger>
          <DialogContent showCloseButton={false}>
            <DialogHeader>
              <DialogTitle>Title</DialogTitle>
              <DialogDescription>Description</DialogDescription>
            </DialogHeader>
            <DialogFooter showCloseButton>
              <DialogClose>Close Manually</DialogClose>
            </DialogFooter>
          </DialogContent>
        </Dialog>

        <Popover open>
          <PopoverAnchor asChild>
            <span>Anchor</span>
          </PopoverAnchor>
          <PopoverTrigger>Open Popover</PopoverTrigger>
          <PopoverContent>
            <PopoverHeader>
              <PopoverTitle>Pop Title</PopoverTitle>
              <PopoverDescription>Pop Desc</PopoverDescription>
            </PopoverHeader>
          </PopoverContent>
        </Popover>

        <Sheet open>
          <SheetTrigger>Open Sheet</SheetTrigger>
          <SheetContent side="left" showCloseButton>
            <SheetHeader>
              <SheetTitle>Sheet Title</SheetTitle>
              <SheetDescription>Sheet Desc</SheetDescription>
            </SheetHeader>
            <SheetFooter>
              <SheetClose>Dismiss Sheet</SheetClose>
            </SheetFooter>
          </SheetContent>
        </Sheet>
      </div>,
    )

    expect(screen.getByText('Close Manually')).toBeInTheDocument()
    expect(screen.getByText('Pop Title')).toBeInTheDocument()
    expect(screen.getByText('Pop Desc')).toBeInTheDocument()
    expect(screen.getByText('Sheet Title')).toBeInTheDocument()
    expect(screen.getByText('Dismiss Sheet')).toBeInTheDocument()
  })

  it('renders DropdownMenu and Select groups, submenus, checkboxes, radios, and scroll buttons', () => {
    render(
      <div>
        <DropdownMenu open>
          <DropdownMenuTrigger>Menu</DropdownMenuTrigger>
          <DropdownMenuPortal>
            <DropdownMenuContent>
              <DropdownMenuGroup>
                <DropdownMenuLabel inset>Group Label</DropdownMenuLabel>
                <DropdownMenuItem inset variant="destructive">
                  Delete <DropdownMenuShortcut>Ctrl+D</DropdownMenuShortcut>
                </DropdownMenuItem>
                <DropdownMenuCheckboxItem checked inset>
                  Check Item
                </DropdownMenuCheckboxItem>
                <DropdownMenuRadioGroup value="a">
                  <DropdownMenuRadioItem value="a" inset>
                    Radio A
                  </DropdownMenuRadioItem>
                </DropdownMenuRadioGroup>
              </DropdownMenuGroup>
              <DropdownMenuSeparator />
              <DropdownMenuSub open>
                <DropdownMenuSubTrigger inset>More</DropdownMenuSubTrigger>
                <DropdownMenuSubContent>
                  <DropdownMenuItem>Sub Item</DropdownMenuItem>
                </DropdownMenuSubContent>
              </DropdownMenuSub>
            </DropdownMenuContent>
          </DropdownMenuPortal>
        </DropdownMenu>

        <Select open defaultValue="one">
          <SelectTrigger size="sm">
            <SelectValue />
          </SelectTrigger>
          <SelectContent position="popper">
            <SelectScrollUpButton />
            <SelectGroup>
              <SelectLabel>Numbers</SelectLabel>
              <SelectItem value="one">One</SelectItem>
              <SelectSeparator />
              <SelectItem value="two">Two</SelectItem>
            </SelectGroup>
            <SelectScrollDownButton />
          </SelectContent>
        </Select>
      </div>,
    )

    expect(screen.getByText('Group Label')).toBeInTheDocument()
    expect(screen.getByText('Ctrl+D')).toBeInTheDocument()
    expect(screen.getByText('Radio A')).toBeInTheDocument()
    expect(screen.getByText('Sub Item')).toBeInTheDocument()
    expect(screen.getByText('Numbers')).toBeInTheDocument()
  })

  it('renders Calendar in label and dropdown modes with week numbers and focused day', () => {
    const selected = new Date(2026, 2, 10)
    render(
      <div>
        <Calendar
          mode="range"
          defaultMonth={new Date(2026, 2, 1)}
          selected={{ from: new Date(2026, 2, 5), to: new Date(2026, 2, 12) }}
          captionLayout="dropdown"
          showWeekNumber
        />
        <Calendar
          mode="single"
          defaultMonth={selected}
          selected={selected}
          captionLayout="label"
          components={{
            DayButton: (props) => (
              <CalendarDayButton
                {...props}
                modifiers={{ ...props.modifiers, focused: props.day.date.getDate() === 10 }}
              />
            ),
          }}
        />
      </div>,
    )

    expect(document.querySelectorAll('[data-slot="calendar"]').length).toBeGreaterThanOrEqual(1)
  })

  it('covers SidebarProvider, Sidebar variants, SidebarMenu subcomponents, and useSidebar error', () => {
    expect(() => renderHook(() => useSidebar())).toThrow('useSidebar must be used within a SidebarProvider.')

    const triggerClick = vi.fn()
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: false,
      media: '(max-width: 767px)',
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)
    Object.defineProperty(window, 'innerWidth', { value: 1200, configurable: true })

    function ControlledSidebar() {
      const [open, setOpen] = useState(true)
      return (
        <TooltipProvider>
          <SidebarProvider open={open} onOpenChange={setOpen}>
            <Sidebar variant="floating" collapsible="icon">
              <SidebarHeader>
                <SidebarInput placeholder="Filter" />
              </SidebarHeader>
              <SidebarContent>
                <SidebarGroup>
                  <SidebarGroupLabel asChild>
                    <span>Group</span>
                  </SidebarGroupLabel>
                  <SidebarGroupAction asChild>
                    <button type="button">Add</button>
                  </SidebarGroupAction>
                  <SidebarGroupContent>
                    <SidebarMenu>
                      <SidebarMenuItem>
                        <SidebarMenuButton asChild isActive tooltip="Home tip">
                          <a href="/">Home</a>
                        </SidebarMenuButton>
                        <SidebarMenuAction asChild showOnHover>
                          <button type="button">MenuAct</button>
                        </SidebarMenuAction>
                        <SidebarMenuBadge>3</SidebarMenuBadge>
                        <SidebarMenuSub>
                          <SidebarMenuSubItem>
                            <SidebarMenuSubButton asChild size="sm" isActive>
                              <a href="/sub">Sublink</a>
                            </SidebarMenuSubButton>
                          </SidebarMenuSubItem>
                        </SidebarMenuSub>
                      </SidebarMenuItem>
                      <SidebarMenuItem>
                        <SidebarMenuButton tooltip={{ children: 'Obj tip' }}>Item2</SidebarMenuButton>
                        <SidebarMenuAction>ActBtn</SidebarMenuAction>
                      </SidebarMenuItem>
                      <SidebarMenuItem>
                        <SidebarMenuSkeleton showIcon />
                        <SidebarMenuSkeleton />
                      </SidebarMenuItem>
                    </SidebarMenu>
                  </SidebarGroupContent>
                </SidebarGroup>
              </SidebarContent>
              <SidebarSeparator />
              <SidebarFooter>Foot</SidebarFooter>
              <SidebarRail />
            </Sidebar>
            <SidebarInset>
              <SidebarTrigger onClick={triggerClick} />
              Main Content
            </SidebarInset>
          </SidebarProvider>
        </TooltipProvider>
      )
    }

    const { rerender, unmount } = render(<ControlledSidebar />)
    fireEvent.click(document.querySelector('[data-sidebar="trigger"]')!)
    fireEvent.click(document.querySelector('[data-sidebar="rail"]')!)
    expect(triggerClick).toHaveBeenCalledOnce()
    fireEvent.keyDown(window, { key: 'b', ctrlKey: true })

    // Collapsible="none" & mobile mode
    unmount()
    Object.defineProperty(window, 'innerWidth', { value: 400, configurable: true })
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: true,
      media: '(max-width: 767px)',
      onchange: null,
      addEventListener: (_e: string, cb: EventListener) => {
        ;(cb as () => void)()
      },
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)

    const { unmount: unmountMobile } = render(
      <TooltipProvider>
        <SidebarProvider defaultOpen>
          <Sidebar collapsible="none">
            <span>StaticSidebar</span>
          </Sidebar>
          <Sidebar>
            <span>MobileSidebar</span>
          </Sidebar>
          <SidebarTrigger />
        </SidebarProvider>
      </TooltipProvider>,
    )
    expect(screen.getByText('StaticSidebar')).toBeInTheDocument()
    fireEvent.click(document.querySelector('[data-sidebar="trigger"]')!)

    // Uncontrolled desktop sidebar: toggle via trigger and no-tooltip menu button
    unmountMobile()
    Object.defineProperty(window, 'innerWidth', { value: 1200, configurable: true })
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: false,
      media: '(max-width: 767px)',
      onchange: null,
      addEventListener: (_e: string, cb: EventListener) => {
        ;(cb as () => void)()
      },
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)

    render(
      <TooltipProvider>
        <SidebarProvider defaultOpen>
          <Sidebar side="right" variant="inset" collapsible="icon">
            <SidebarGroup>
              <SidebarGroupLabel>PlainLabel</SidebarGroupLabel>
              <SidebarGroupAction>PlainGroupAct</SidebarGroupAction>
              <SidebarMenu>
                <SidebarMenuItem>
                  <SidebarMenuButton tooltip="CollapsedTip">PlainBtn</SidebarMenuButton>
                  <SidebarMenuButton>NoTipBtn</SidebarMenuButton>
                  <SidebarMenuSub>
                    <SidebarMenuSubItem>
                      <SidebarMenuSubButton size="md">PlainSub</SidebarMenuSubButton>
                    </SidebarMenuSubItem>
                  </SidebarMenuSub>
                </SidebarMenuItem>
              </SidebarMenu>
            </SidebarGroup>
          </Sidebar>
          <SidebarInset>
            <SidebarTrigger />
          </SidebarInset>
        </SidebarProvider>
      </TooltipProvider>,
    )
    fireEvent.click(document.querySelector('[data-sidebar="trigger"]')!)
    fireEvent.click(document.querySelector('[data-sidebar="trigger"]')!)
    void rerender
  })
})
