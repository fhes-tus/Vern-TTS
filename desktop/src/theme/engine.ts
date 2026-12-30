// Android's colour engine (VeritasThemeUi.kt, VeritasPlatformPacks.kt, CustomAccentScheme.kt, VernMaterial.kt),
// step for step: a palette, changed by the theme pack and the reader's accent, ends as CSS variables.
import raw from './schemes.json';

export type Pack = 'neumorphic' | 'material_you' | 'liquid_glass' | 'one_ui';
export type Scheme = Record<Role, string> & { dark: boolean };
const roles = [
  'primary',
  'onPrimary',
  'primaryContainer',
  'onPrimaryContainer',
  'secondary',
  'onSecondary',
  'secondaryContainer',
  'onSecondaryContainer',
  'tertiary',
  'onTertiary',
  'tertiaryContainer',
  'onTertiaryContainer',
  'background',
  'onBackground',
  'surface',
  'onSurface',
  'surfaceVariant',
  'onSurfaceVariant',
  'surfaceContainerLowest',
  'surfaceContainerLow',
  'surfaceContainer',
  'surfaceContainerHigh',
  'surfaceContainerHighest',
  'outline',
  'outlineVariant',
  'error',
  'onError',
  'errorContainer',
  'onErrorContainer',
] as const;
type Role = (typeof roles)[number];

export const packs: { id: Pack; name: string }[] = [
  { id: 'neumorphic', name: 'Neumorphic' },
  { id: 'material_you', name: 'Material You' },
  { id: 'liquid_glass', name: 'Liquid Glass' },
  { id: 'one_ui', name: 'One UI' },
];
export const families = [
  { id: 'sage', name: 'Sage', light: 'light', dark: 'dark' },
  { id: 'midnight', name: 'Midnight', light: 'midnight_light', dark: 'midnight_dark' },
  { id: 'dracula', name: 'Dracula', light: 'dracula_light', dark: 'dracula' },
  { id: 'github', name: 'GitHub', light: 'github_light', dark: 'github_dark' },
  { id: 'bw_gradient', name: 'B/W Gradient', light: 'bw_gradient_light', dark: 'bw_gradient_dark' },
  { id: 'neon', name: 'Neon', light: 'neon', dark: 'neon' },
];

type RGB = [number, number, number];
const rgb = (hex: string): RGB => [1, 3, 5].map((at) => parseInt(hex.slice(at, at + 2), 16)) as RGB;
const hex = (color: RGB) =>
  '#' +
  color
    .map((part) =>
      Math.round(Math.max(0, Math.min(255, part)))
        .toString(16)
        .padStart(2, '0'),
    )
    .join('');
export const blend = (a: string, b: string, amount: number) => {
  const [first, second] = [rgb(a), rgb(b)];
  return hex(first.map((part, at) => part * (1 - amount) + second[at] * amount) as RGB);
};
export const alpha = (color: string, amount: number) => `rgb(${rgb(color).join(' ')} / ${amount})`;
export function luminance(color: string) {
  const [r, g, b] = rgb(color).map((part) => {
    const c = part / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return r * 0.2126 + g * 0.7152 + b * 0.0722;
}
export function contrast(a: string, b: string) {
  const [first, second] = [luminance(a), luminance(b)];
  return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
}
const BLACK = '#000000';
const WHITE = '#ffffff';
/** Moves a colour towards black or white only as far as the contrast needs, keeping its hue. */
export function readable(color: string, on: string, ratio = 4.5) {
  if (contrast(color, on) >= ratio) return color;
  const end = contrast(BLACK, on) >= contrast(WHITE, on) ? BLACK : WHITE;
  for (let step = 1; step <= 20; step++) {
    const next = blend(color, end, step / 20);
    if (contrast(next, on) >= ratio) return next;
  }
  return end;
}
export const inkOn = (fill: string) => (contrast(WHITE, fill) >= 4.5 ? WHITE : '#15161a');

function withReadableInk(base: Scheme): Scheme {
  const ink = (background: string, preferred: string) =>
    contrast(background, preferred) >= 4.5
      ? preferred
      : contrast(background, BLACK) >= contrast(background, WHITE)
        ? BLACK
        : WHITE;
  return {
    ...base,
    onPrimary: ink(base.primary, base.onPrimary),
    onSecondary: ink(base.secondary, base.onSecondary),
    onTertiary: ink(base.tertiary, base.onTertiary),
    onPrimaryContainer: ink(base.primaryContainer, base.onPrimaryContainer),
    onSecondaryContainer: ink(base.secondaryContainer, base.onSecondaryContainer),
    onTertiaryContainer: ink(base.tertiaryContainer, base.onTertiaryContainer),
    onError: ink(base.error, base.onError),
    onErrorContainer: ink(base.errorContainer, base.onErrorContainer),
  };
}

function palette(id: string): Scheme {
  const all = raw as unknown as Record<string, Partial<Scheme> & { dark: boolean }>;
  const found = all[id === 'dark' ? '_else' : id] ?? all.light;
  const dark = found.dark;
  const full = {
    onPrimary: dark ? '#17201c' : WHITE,
    onSecondary: dark ? '#17201c' : WHITE,
    onTertiary: dark ? '#17201c' : WHITE,
    error: dark ? '#f2b8b5' : '#b3261e',
    onError: dark ? '#601410' : WHITE,
    errorContainer: dark ? '#8c1d18' : '#f9dedc',
    onErrorContainer: dark ? '#f9dedc' : '#410e0b',
    onBackground: found.onSurface,
    ...found,
  } as Scheme;
  return full;
}

function clay(base: Scheme, amoled: boolean): Scheme {
  const dark = luminance(base.background) < 0.3;
  const page =
    dark && amoled
      ? BLACK
      : dark
        ? blend('#26282d', base.primary, 0.035)
        : blend('#e6e9ef', base.primary, 0.02);
  const card = dark && amoled ? blend('#15161a', base.primary, 0.03) : page;
  const lifted = blend(card, WHITE, dark ? 0.035 : 0.3);
  const sunk = blend(card, BLACK, dark ? 0.16 : 0.045);
  const ink = dark ? '#f1f1f3' : blend('#2f3440', base.onSurface, 0.2);
  const quiet = readable(dark ? '#b9bcc4' : '#6b7180', sunk, 4.6);
  const tint = (color: string) => blend(card, color, dark ? 0.2 : 0.16);
  return withReadableInk({
    ...base,
    background: page,
    onBackground: ink,
    surface: card,
    onSurface: ink,
    surfaceVariant: sunk,
    onSurfaceVariant: quiet,
    surfaceContainerLowest: page,
    surfaceContainerLow: card,
    surfaceContainer: card,
    surfaceContainerHigh: card,
    surfaceContainerHighest: lifted,
    primaryContainer: tint(base.primary),
    onPrimaryContainer: ink,
    secondaryContainer: tint(base.secondary),
    onSecondaryContainer: ink,
    tertiaryContainer: tint(base.tertiary),
    onTertiaryContainer: ink,
    outline: blend(card, ink, 0.38),
    outlineVariant: blend(card, ink, 0.12),
  });
}

function darkLadder(base: Scheme, amoled: boolean): Scheme {
  const page = blend('#141414', base.primary, 0.025);
  const card = blend('#222222', base.primary, 0.035);
  const raised = blend('#2b2b2b', base.primary, 0.04);
  const ink = '#f2f2f1';
  return withReadableInk({
    ...base,
    background: amoled ? BLACK : page,
    onBackground: ink,
    surface: amoled ? page : card,
    onSurface: ink,
    surfaceContainerLowest: amoled ? BLACK : page,
    surfaceContainerLow: amoled ? page : blend(page, card, 0.55),
    surfaceContainer: amoled ? page : card,
    surfaceContainerHigh: amoled ? card : raised,
    surfaceContainerHighest: blend(raised, ink, 0.035),
    surfaceVariant: amoled ? card : raised,
    onSurfaceVariant: '#bfc1c4',
    outline: blend(raised, ink, 0.24),
    outlineVariant: blend(amoled ? page : card, ink, 0.1),
  });
}

function materialYou(base: Scheme, amoled: boolean): Scheme {
  const { primary: hue, secondary, tertiary } = base;
  const tint = (on: string, amount: number, color = hue) => blend(on, color, amount);
  if (luminance(base.background) < 0.3) {
    const page = amoled ? BLACK : tint('#131316', 0.045);
    return withReadableInk({
      ...base,
      background: page,
      onBackground: tint('#e6e1e6', 0.08),
      surface: tint('#131316', 0.045),
      onSurface: tint('#e6e1e6', 0.08),
      onSurfaceVariant: tint('#c9c5cc', 0.12),
      surfaceVariant: tint('#2e2e33', 0.08),
      surfaceContainerLowest: amoled ? BLACK : tint('#0e0e11', 0.03),
      surfaceContainerLow: tint('#1b1b1f', 0.06),
      surfaceContainer: tint('#1f1f23', 0.07),
      surfaceContainerHigh: tint('#29292e', 0.09),
      surfaceContainerHighest: tint('#313136', 0.06),
      primaryContainer: tint('#26262b', 0.34),
      onPrimaryContainer: tint(WHITE, 0.22),
      secondaryContainer: tint('#2a2a2f', 0.24, secondary),
      onSecondaryContainer: tint(WHITE, 0.16, secondary),
      tertiaryContainer: tint('#2a2a2f', 0.26, tertiary),
      onTertiaryContainer: tint(WHITE, 0.16, tertiary),
      outline: tint('#938f96', 0.12),
      outlineVariant: tint('#47464c', 0.12),
    });
  }
  return withReadableInk({
    ...base,
    background: tint(WHITE, 0.06),
    onBackground: tint('#1b1b1f', 0.08),
    surface: tint(WHITE, 0.06),
    onSurface: tint('#1b1b1f', 0.08),
    onSurfaceVariant: tint('#47464c', 0.12),
    surfaceVariant: tint(WHITE, 0.15),
    surfaceContainerLowest: WHITE,
    surfaceContainerLow: tint(WHITE, 0.045),
    surfaceContainer: tint(WHITE, 0.09),
    surfaceContainerHigh: tint(WHITE, 0.12),
    surfaceContainerHighest: tint(WHITE, 0.16),
    primaryContainer: tint(WHITE, 0.26),
    onPrimaryContainer: tint(hue, 0.62, BLACK),
    secondaryContainer: tint(WHITE, 0.22, secondary),
    onSecondaryContainer: tint(secondary, 0.62, BLACK),
    tertiaryContainer: tint(WHITE, 0.24, tertiary),
    onTertiaryContainer: tint(tertiary, 0.62, BLACK),
    outline: tint('#79767d', 0.12),
    outlineVariant: tint('#cac7ce', 0.12),
  });
}

function oneUi(base: Scheme): Scheme {
  const dark = luminance(base.background) < 0.3;
  const tint = (on: string, amount: number) => blend(on, base.primary, amount);
  return withReadableInk({
    ...base,
    ...(dark
      ? {
          background: BLACK,
          onBackground: '#fafafc',
          surface: '#17171a',
          onSurface: '#fafafc',
          onSurfaceVariant: '#a6a8ae',
          surfaceVariant: '#2b2b2f',
          surfaceContainerLowest: BLACK,
          surfaceContainerLow: '#17171a',
          surfaceContainer: '#1c1c1f',
          surfaceContainerHigh: '#242428',
          surfaceContainerHighest: '#2e2e33',
          primaryContainer: tint('#1c1c1f', 0.26),
          onPrimaryContainer: '#fafafc',
          secondaryContainer: '#2b2b2f',
          onSecondaryContainer: '#fafafc',
          outline: '#5a5b61',
          outlineVariant: '#303136',
        }
      : {
          background: '#f1f1f4',
          onBackground: '#0b0b0d',
          surface: '#f1f1f4',
          onSurface: '#0b0b0d',
          onSurfaceVariant: '#5e6067',
          surfaceVariant: '#e4e5e9',
          surfaceContainerLowest: WHITE,
          surfaceContainerLow: '#fafafc',
          surfaceContainer: WHITE,
          surfaceContainerHigh: '#edeef1',
          surfaceContainerHighest: '#e4e5e9',
          primaryContainer: tint(WHITE, 0.16),
          onPrimaryContainer: '#0b0b0d',
          secondaryContainer: '#e4e5e9',
          onSecondaryContainer: '#0b0b0d',
          outline: '#9a9ca3',
          outlineVariant: '#e2e3e7',
        }),
  });
}

function packed(base: Scheme, pack: Pack, id: string, amoled: boolean): Scheme {
  if (id.includes('high_contrast')) return base;
  const black = amoled || id === 'amoled';
  if (pack === 'neumorphic') return clay(base, black);
  if (pack === 'material_you') return materialYou(base, black);
  if (pack === 'one_ui') return oneUi(base);
  if (id === 'amoled') return darkLadder(base, true);
  return luminance(base.background) < 0.3 ? darkLadder(base, amoled) : withReadableInk(base);
}

export type Look = {
  pack: Pack;
  family: string;
  mode: 'light' | 'dark' | 'system';
  accent: string;
  amoled: boolean;
  reduceTransparency: boolean;
};
export function schemeId(look: Pick<Look, 'family' | 'mode'>, systemDark: boolean) {
  const family = families.find((one) => one.id === look.family);
  const dark = look.mode === 'dark' || (look.mode === 'system' && systemDark);
  if (family) return dark ? family.dark : family.light;
  return look.family in raw ? look.family : dark ? 'dark' : 'light';
}
export function scheme(look: Look, systemDark: boolean): Scheme {
  const id = schemeId(look, systemDark);
  const base = palette(id);
  const accent = /^#[0-9a-f]{6}$/i.test(look.accent) ? look.accent.toLowerCase() : '';
  if (!accent || id.includes('high_contrast')) return packed(base, look.pack, id, look.amoled);
  const seeds = { primary: accent, secondary: accent, tertiary: accent };
  if (look.pack === 'material_you' || look.pack === 'one_ui')
    return packed({ ...base, ...seeds }, look.pack, id, look.amoled);
  const first = packed(base, look.pack, id, look.amoled);
  const dark = luminance(first.background) < 0.3;
  const tinted = withReadableInk({
    ...first,
    ...seeds,
    primaryContainer: blend(first.surface, accent, dark ? 0.24 : 0.18),
    secondaryContainer: blend(first.surface, accent, dark ? 0.18 : 0.12),
    tertiaryContainer: blend(first.surface, accent, dark ? 0.14 : 0.09),
  });
  return dark && look.pack !== 'neumorphic'
    ? darkLadder(tinted, look.amoled || id === 'amoled')
    : tinted;
}

const radii: Record<Pack, { card: number; compact: number; chip: number; field: number; sheet: number }> = {
  neumorphic: { card: 24, compact: 18, chip: 14, field: 14, sheet: 26 },
  material_you: { card: 28, compact: 28, chip: 99, field: 20, sheet: 34 },
  liquid_glass: { card: 34, compact: 28, chip: 99, field: 20, sheet: 34 },
  one_ui: { card: 26, compact: 18, chip: 16, field: 16, sheet: 28 },
};

/** Every CSS variable the kit uses. */
export function cssVariables(look: Look, systemDark: boolean): Record<string, string> {
  const id = schemeId(look, systemDark);
  const s = scheme(look, systemDark);
  const highContrast = id.includes('high_contrast');
  const dark = luminance(s.background) < 0.3;
  const soft = look.pack === 'neumorphic' && !highContrast;
  const glass = look.pack === 'liquid_glass' && !highContrast && !look.reduceTransparency;
  const page = s.background;
  const card = soft
    ? page === BLACK
      ? s.surface
      : page
    : highContrast
      ? s.surface
      : look.pack === 'material_you'
        ? dark
          ? blend(page, s.surfaceContainerHigh, 0.8)
          : s.surfaceContainerLowest
        : look.pack === 'one_ui'
          ? dark
            ? blend(page, WHITE, 0.105)
            : WHITE
          : glass
            ? blend(page, WHITE, dark ? 0.09 : 0.62)
            : blend(blend(page, s.onSurface, 0.06), s.primary, 0.03);
  const well = soft
    ? blend(card, BLACK, dark ? 0.18 : 0.05)
    : look.pack === 'material_you'
      ? s.surfaceContainerHighest
      : look.pack === 'one_ui'
        ? dark
          ? blend(card, WHITE, 0.1)
          : '#e4e5e9'
        : glass
          ? blend(page, BLACK, dark ? 0.26 : 0.055)
          : s.surfaceVariant;
  const radius = radii[look.pack];
  const light = dark ? 'rgb(255 255 255 / .085)' : 'rgb(255 255 255 / .96)';
  const shade = dark ? 'rgb(0 0 0 / .66)' : alpha(blend(page, '#8c97ae', 0.78), 0.62);
  const line = highContrast ? `inset 0 0 0 1px ${s.outline}` : '';
  const raised = (lift: number) =>
    soft
      ? `${lift}px ${lift}px ${lift * 2.5}px ${shade}, -${lift}px -${lift}px ${lift * 2.5}px ${light}`
      : glass
        ? `inset 0 1px 0 rgb(255 255 255 / ${dark ? 0.16 : 0.75}), inset 0 0 0 1px rgb(255 255 255 / ${dark ? 0.07 : 0.35}), 0 ${lift}px ${lift * 4}px rgb(20 30 40 / ${dark ? 0.32 : 0.1})`
        : line || 'none';
  const sunk = soft
    ? `inset 3px 3px 6px ${shade}, inset -3px -3px 6px ${light}`
    : glass
      ? `inset 0 1px 3px rgb(0 0 0 / ${dark ? 0.4 : 0.12})`
      : line || 'none';
  const accentFace = soft
    ? `linear-gradient(135deg, ${blend(s.primary, WHITE, 0.04)}, ${s.primary} 50%, ${blend(s.primary, BLACK, 0.04)})`
    : s.primary;
  const amount = dark ? 0.26 : 0.3;
  const pageFace = glass
    ? `radial-gradient(60vmax circle at 8% 30%, ${alpha(s.primary, amount)}, transparent), radial-gradient(55vmax circle at 102% 56%, ${alpha(s.tertiary, amount)}, transparent), radial-gradient(60vmax circle at 30% 100%, ${alpha(s.primary, amount)}, transparent), ${page}`
    : page;
  const variables: Record<string, string> = {
    page,
    'page-face': pageFace,
    card: glass ? alpha(blend(page, WHITE, dark ? 0.14 : 0.8), dark ? 0.5 : 0.58) : card,
    'card-solid': card,
    well,
    bar: glass ? alpha(blend(page, WHITE, dark ? 0.1 : 0.7), dark ? 0.62 : 0.66) : soft ? card : s.surface,
    sheet: glass
      ? alpha(blend(page, WHITE, dark ? 0.08 : 0.72), 0.88)
      : look.pack === 'one_ui' && !dark
        ? '#fafafc'
        : look.pack === 'liquid_glass' || look.pack === 'material_you'
          ? s.surfaceContainerLow
          : s.surface,
    blur: glass ? 'blur(28px) saturate(1.7)' : 'none',
    'accent-face': accentFace,
    'accent-ink': readable(s.primary, card),
    'ribbon-ink': readable(s.tertiary, card),
    'error-ink': readable(s.error, card),
    hero: soft || !dark ? blend(s.primaryContainer, card, 0.35) : blend(s.primaryContainer, page, 0.3),
    raised: raised(6),
    'raised-small': raised(4),
    'raised-key': raised(3),
    floating: soft
      ? raised(5)
      : glass
        ? raised(8)
        : line
          ? line
          : `0 6px 24px rgb(0 0 0 / ${dark ? 0.5 : 0.14})`,
    sunk,
    flame: dark ? '#ff9248' : '#e8590c',
    award: dark ? '#f2c14e' : '#b7791f',
    'radius-card': `${radius.card}px`,
    'radius-compact': `${radius.compact}px`,
    'radius-chip': `${radius.chip}px`,
    'radius-field': `${radius.field}px`,
    'radius-sheet': `${radius.sheet}px`,
    'press-scale': soft ? '1' : '.98',
  };
  for (const role of roles)
    variables[role.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)] = s[role];
  return Object.fromEntries(
    Object.entries(variables).map(([name, value]) => [`--${name}`, value]),
  );
}
export const isDark = (look: Look, systemDark: boolean) =>
  luminance(scheme(look, systemDark).background) < 0.3;
