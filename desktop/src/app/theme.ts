import { useLayoutEffect, useSyncExternalStore } from 'react';
import { cssVariables, isDark, type Look } from '../theme/engine';
import type { Settings, Ui } from '../types';
import { useApp } from './store';

const query = matchMedia('(prefers-color-scheme: dark)');
export const useSystemDark = () =>
  useSyncExternalStore(
    (changed) => {
      query.addEventListener('change', changed);
      return () => query.removeEventListener('change', changed);
    },
    () => query.matches,
  );
export function lookOf(settings: Settings, ui: Ui): Look {
  // Older versions kept black and high-contrast themes as families of their own.
  const strong = ui.highContrast || /high_contrast/.test(settings.colorTheme);
  const dark = settings.theme === 'dark' || (settings.theme === 'system' && query.matches);
  return {
    pack: ui.pack,
    family: strong ? (dark ? 'dark_high_contrast' : 'white_high_contrast') : settings.colorTheme === 'amoled' ? 'sage' : settings.colorTheme,
    mode: settings.theme,
    accent: settings.accentColor,
    amoled: ui.amoled || settings.colorTheme === 'amoled',
    reduceTransparency: settings.reduceTransparency,
  };
}
export const uiFonts: { id: Ui['uiFont']; name: string; ui: string; book: string }[] = [
  { id: 'crisp', name: 'Crisp', ui: "Outfit, 'Segoe UI', sans-serif", book: 'Literata, Georgia, serif' },
  { id: 'gazette', name: 'Gazette', ui: 'Bitter, Georgia, serif', book: 'Bitter, Georgia, serif' },
  { id: 'typewriter', name: 'Typewriter', ui: "'Times New Roman', Times, serif", book: "'Times New Roman', Times, serif" },
  { id: 'atkinson', name: 'Atkinson', ui: "Atkinson, 'Segoe UI', sans-serif", book: 'Atkinson, sans-serif' },
  { id: 'system', name: 'System', ui: "'Segoe UI', system-ui, sans-serif", book: 'Literata, Georgia, serif' },
];
export function useTheme() {
  const settings = useApp((s) => s.settings);
  const ui = useApp((s) => s.ui);
  const system = useSystemDark();
  useLayoutEffect(() => {
    const root = document.documentElement;
    const look = lookOf(settings, ui);
    for (const [name, value] of Object.entries(cssVariables(look, system))) root.style.setProperty(name, value);
    const font = uiFonts.find((one) => one.id === ui.uiFont) ?? uiFonts[0];
    root.style.setProperty('--ui', font.ui);
    root.style.setProperty('--book', font.book);
    const dark = isDark(look, system);
    root.dataset.pack = look.pack;
    root.toggleAttribute('data-dark', dark);
    root.toggleAttribute('data-contrast', look.family.includes('high_contrast'));
    root.toggleAttribute('data-still', settings.reduceMotion);
    root.style.colorScheme = dark ? 'dark' : 'light';
  }, [settings, ui, system]);
}
