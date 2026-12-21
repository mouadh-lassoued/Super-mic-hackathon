import { fireEvent, render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it } from 'vitest'
import ThemeToggle from './components/ThemeToggle'
import { useTheme } from './hooks/useTheme'

function Harness() {
  const { theme, toggleTheme } = useTheme()
  return <ThemeToggle theme={theme} onToggle={toggleTheme} />
}

function stubMatchMedia(matches: boolean) {
  window.matchMedia = ((query: string) => ({
    matches,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  })) as unknown as typeof window.matchMedia
}

describe('theme', () => {
  beforeEach(() => {
    localStorage.clear()
    delete document.documentElement.dataset.theme
    stubMatchMedia(false)
  })

  it('defaults to light and applies the theme attribute', () => {
    render(<Harness />)
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(screen.getByRole('button', { name: 'Switch to dark mode' })).toBeInTheDocument()
  })

  it('toggles to dark and persists the choice', () => {
    render(<Harness />)
    fireEvent.click(screen.getByRole('button', { name: 'Switch to dark mode' }))
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(localStorage.getItem('super-mario-theme')).toBe('dark')
    expect(screen.getByRole('button', { name: 'Switch to light mode' })).toBeInTheDocument()
  })

  it('restores the stored theme on mount', () => {
    localStorage.setItem('super-mario-theme', 'dark')
    render(<Harness />)
    expect(document.documentElement.dataset.theme).toBe('dark')
  })

  it('follows the system preference when nothing is stored', () => {
    stubMatchMedia(true)
    render(<Harness />)
    expect(document.documentElement.dataset.theme).toBe('dark')
  })
})
