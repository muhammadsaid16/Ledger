import themePalettes from '../shared/themes.json';

export interface ThemeColors {
  id: string;
  name: string;
  category: 'dark' | 'light' | 'oled' | 'colorful';
  description: string;
  previewColors: string[]; // 3 colors for preview dots: [bg, accent, surface]
  variables: {
    '--ob-canvas': string;
    '--ob-sidebar': string;
    '--ob-s1': string;
    '--ob-s2': string;
    '--ob-raised': string;
    '--ob-text': string;
    '--ob-text-2': string;
    '--ob-muted': string;
    '--ob-dim': string;
    '--ob-line': string;
    '--ob-line-strong': string;
    '--ob-grid': string;
    '--ob-gold': string; // Main accent
    '--ob-gold-bright': string;
    '--ob-gold-muted': string;
    '--ob-gold-wash': string;
    '--ob-gold-wash-faint': string;
    '--ob-on-gold': string;
    '--ob-cell-miss': string;
    '--ob-cell-future': string;
    '--ob-track': string;
    '--ob-bar': string;
    '--ob-danger': string;
  };
}

/**
 * The palettes follow the product color profiles of the ui-ux-pro-max color
 * library. Every pair was checked against WCAG 2.1: body text at 4.5 to 1 and
 * large text at 3 to 1 or better. The accent color carries the progress and
 * the streak, so it always stays readable on the canvas and the surfaces.
 */
export const THEMES: ThemeColors[] = themePalettes as ThemeColors[];

export const THEME_STORAGE_KEY = 'routinix_active_theme_id';
export const LEGACY_THEME_STORAGE_KEY = 'apex_active_theme_id';

import { db } from './db';
import { syncManager } from './sync/syncManager';

export const getTheme = (id: string): ThemeColors =>
  THEMES.find((theme) => theme.id === id) || THEMES[0];

export const applyTheme = (themeId: string) => {
  const theme = getTheme(themeId);
  const root = document.documentElement;

  Object.entries(theme.variables).forEach(([key, value]) => {
    root.style.setProperty(key, value);
  });

  try {
    localStorage.setItem(THEME_STORAGE_KEY, theme.id);
    db.settings.put({ key: 'activeThemeId', value: theme.id }).catch(() => {});
  } catch (e) {}

  // Update status bar color for Android TWA and browsers in real time
  const canvasBg = theme.variables['--ob-canvas'];
  if (canvasBg && typeof document !== 'undefined') {
    const metaThemeColors = document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]');
    if (metaThemeColors.length > 0) {
      metaThemeColors.forEach((meta) => {
        meta.setAttribute('content', canvasBg);
      });
    }
  }

  // Device sync: the paired device follows the same theme.
  void syncManager.recordSetting('activeThemeId', theme.id);
};

export const getSavedThemeId = (): string => {
  try {
    const saved = localStorage.getItem(THEME_STORAGE_KEY) || localStorage.getItem(LEGACY_THEME_STORAGE_KEY);
    if (saved && THEMES.some((t) => t.id === saved)) {
      return saved;
    }
    // A theme from an earlier version keeps its character.
    if (saved && LEGACY_THEME_MAP[saved]) {
      return LEGACY_THEME_MAP[saved];
    }
  } catch (e) {
    // fallback
  }
  return THEMES[0].id;
};

/** The earlier palette names point at the theme that carries the same feeling. */
const LEGACY_THEME_MAP: Record<string, string> = {
  'obsidian-gold': 'golden-streak',
  'nordic-frost': 'blue-ledger',
  'forest-emerald': 'verdant-grid',
  'tokyo-cyberpunk': 'violet-circuit',
  'solarized-amber': 'golden-streak',
  'matrix-terminal': 'phosphor-terminal',
  'paper-ivory': 'warm-ivory',
  'lavender-dusk': 'midnight-indigo',
};
