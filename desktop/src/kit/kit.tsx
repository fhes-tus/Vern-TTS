import {
  createContext,
  useContext,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type ButtonHTMLAttributes,
  type InputHTMLAttributes,
  type ReactNode,
} from 'react';
import { createPortal } from 'react-dom';
import { icons, type IconName } from './icons';
import { logo } from './logo';

const cx = (...names: (string | false | undefined | null)[]) => names.filter(Boolean).join(' ');

export function Icon({ name, size = 24, className }: { name: IconName; size?: number; className?: string }) {
  // These few are drawn on a smaller grid.
  const own = /^(nav_(study|notebook)|push_pin)/.test(name);
  return (
    <svg
      viewBox={own ? '0 0 24 24' : '0 -960 960 960'}
      width={size}
      height={size}
      fill="currentColor"
      aria-hidden="true"
      className={cx('icon', className)}
    >
      <path d={icons[name]} fillRule={own && name !== 'nav_study_fill' ? 'evenodd' : undefined} />
    </svg>
  );
}
export function Logo({ size = 28 }: { size?: number }) {
  return (
    <svg viewBox="0 0 966 745" height={size} fill="currentColor" aria-hidden="true">
      <path fillRule="evenodd" d={logo} />
    </svg>
  );
}

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  kind?: 'main' | 'quiet' | 'text' | 'danger';
  icon?: IconName;
};
/** `main` is the one filled action of a page or sheet. */
export function Button({ kind = 'quiet', icon, className, children, ...rest }: ButtonProps) {
  return (
    <button type="button" className={cx('btn', kind, className)} {...rest}>
      {icon && <Icon name={icon} size={20} />}
      {children}
    </button>
  );
}
type IconButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  icon: IconName;
  label: string;
  size?: number;
  /** A round key of its own, as in the reader; plain icons sit directly on the page. */
  raised?: boolean;
  on?: boolean;
};
export function IconButton({ icon, label, size = 24, raised, on, className, ...rest }: IconButtonProps) {
  return (
    <button
      type="button"
      className={cx('icon-btn', raised && 'key', on && 'on', className)}
      aria-label={label}
      title={label}
      aria-pressed={on}
      {...rest}
    >
      <Icon name={icon} size={size} />
    </button>
  );
}
export function Chip({
  on,
  className,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { on?: boolean }) {
  return <button type="button" className={cx('chip', on && 'on', className)} aria-pressed={!!on} {...rest} />;
}
export function Chips<T extends string>({
  options,
  value,
  onChange,
  label,
}: {
  options: readonly (readonly [T, string])[];
  value: T;
  onChange: (value: T) => void;
  label: string;
}) {
  return (
    <div className="chips" role="group" aria-label={label}>
      {options.map(([id, name]) => (
        <Chip key={id} on={id === value} onClick={() => onChange(id)}>
          {name}
        </Chip>
      ))}
    </div>
  );
}
/** One pressed well with a raised current choice. */
export function Segments<T extends string>({
  options,
  value,
  onChange,
  label,
}: {
  options: readonly (readonly [T, ReactNode])[];
  value: T;
  onChange: (value: T) => void;
  label: string;
}) {
  return (
    <div className="segments" role="group" aria-label={label}>
      {options.map(([id, name]) => (
        <button
          type="button"
          key={id}
          className={id === value ? 'on' : ''}
          aria-pressed={id === value}
          onClick={() => onChange(id)}
        >
          {name}
        </button>
      ))}
    </div>
  );
}
export function Tabs<T extends string>({
  options,
  value,
  onChange,
}: {
  options: readonly (readonly [T, string])[];
  value: T;
  onChange: (value: T) => void;
}) {
  return (
    <div className="tabs" role="tablist">
      {options.map(([id, name]) => (
        <button type="button" key={id} role="tab" aria-selected={id === value} onClick={() => onChange(id)}>
          {name}
        </button>
      ))}
    </div>
  );
}
export function Card({
  children,
  className,
  onClick,
}: {
  children: ReactNode;
  className?: string;
  onClick?: () => void;
}) {
  return onClick ? (
    <button type="button" className={cx('card', 'press', className)} onClick={onClick}>
      {children}
    </button>
  ) : (
    <div className={cx('card', className)}>{children}</div>
  );
}
export function Group({ children, className }: { children: ReactNode; className?: string }) {
  return <div className={cx('card', 'group', className)}>{children}</div>;
}
/** The icon hues of Android's settings list. */
export type Hue = 'violet' | 'teal' | 'pink' | 'orange' | 'green' | 'blue' | 'plain';
export function Row({
  icon,
  hue = 'plain',
  title,
  detail,
  end,
  onClick,
  disabled,
  href,
}: {
  icon?: IconName;
  hue?: Hue;
  title: ReactNode;
  detail?: ReactNode;
  end?: ReactNode;
  onClick?: () => void;
  disabled?: boolean;
  href?: string;
}) {
  const inside = (
    <>
      {icon && (
        <span className={cx('row-icon', hue)}>
          <Icon name={icon} />
        </span>
      )}
      <span className="row-text">
        <span className="row-title">{title}</span>
        {detail && <span className="row-detail">{detail}</span>}
      </span>
      {end ?? (onClick || href ? <Icon name="chevron_right" className="quiet" /> : null)}
    </>
  );
  return onClick ? (
    <button type="button" className="row" onClick={onClick} disabled={disabled}>
      {inside}
    </button>
  ) : (
    <div className="row">{inside}</div>
  );
}
export function Switch({
  checked,
  onChange,
  label,
  disabled,
}: {
  checked: boolean;
  onChange: (value: boolean) => void;
  label: string;
  disabled?: boolean;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      className="switch"
      onClick={() => onChange(!checked)}
    >
      <span>{checked && <Icon name="check" size={14} />}</span>
    </button>
  );
}
export function SwitchRow({
  title,
  detail,
  checked,
  onChange,
  icon,
  hue,
  disabled,
}: {
  title: string;
  detail?: string;
  checked: boolean;
  onChange: (value: boolean) => void;
  icon?: IconName;
  hue?: Hue;
  disabled?: boolean;
}) {
  return (
    <Row
      title={title}
      detail={detail}
      icon={icon}
      hue={hue}
      end={<Switch label={title} checked={checked} onChange={onChange} disabled={disabled} />}
    />
  );
}
export function Slider({
  label,
  value,
  min,
  max,
  step = 0.05,
  onChange,
  show,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  step?: number;
  onChange: (value: number) => void;
  show?: (value: number) => string;
}) {
  // The thumb follows the hand at once; the saved value follows when it rests.
  const [live, setLive] = useState(value);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => setLive(value), [value]);
  useEffect(() => () => clearTimeout(timer.current), []);
  const change = (next: number) => {
    const rounded = Math.round(Math.max(min, Math.min(max, next)) * 1000) / 1000;
    setLive(rounded);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => onChange(rounded), 160);
  };
  return (
    <div className="slider-row">
      <div className="slider-head">
        <span>{label}</span>
        <span className="quiet">{show ? show(live) : live}</span>
      </div>
      <div className="slider-line">
        <button type="button" aria-label={`Less: ${label}`} onClick={() => change(live - step)}>
          −
        </button>
        <input
          type="range"
          aria-label={label}
          min={min}
          max={max}
          step={step}
          value={live}
          style={{ '--fill': `${((live - min) / (max - min)) * 100}%` } as React.CSSProperties}
          onChange={(event) => change(Number(event.target.value))}
        />
        <button type="button" aria-label={`More: ${label}`} onClick={() => change(live + step)}>
          +
        </button>
      </div>
    </div>
  );
}
export function Field({
  label,
  className,
  ...rest
}: InputHTMLAttributes<HTMLInputElement> & { label: string }) {
  return (
    <label className={cx('field', className)}>
      <span>{label}</span>
      <input {...rest} />
    </label>
  );
}
export function Select<T extends string>({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: T;
  options: readonly (readonly [T, string])[];
  onChange: (value: T) => void;
}) {
  return (
    <label className="field">
      <span>{label}</span>
      <select value={value} onChange={(event) => onChange(event.target.value as T)}>
        {options.map(([id, name]) => (
          <option key={id} value={id}>
            {name}
          </option>
        ))}
      </select>
      <Icon name="expand_more" size={20} />
    </label>
  );
}
export function SearchField({
  value,
  onChange,
  placeholder,
  autoFocus,
}: {
  value: string;
  onChange: (value: string) => void;
  placeholder: string;
  autoFocus?: boolean;
}) {
  return (
    <label className="search">
      <Icon name="search" size={20} />
      <input
        type="search"
        aria-label={placeholder}
        placeholder={placeholder}
        value={value}
        autoFocus={autoFocus}
        onChange={(event) => onChange(event.target.value)}
      />
    </label>
  );
}
export function Progress({ value, active }: { value: number; active?: boolean }) {
  return (
    <span
      className={cx('progress', active && 'active')}
      role="progressbar"
      aria-valuenow={Math.round(value * 100)}
      aria-valuemin={0}
      aria-valuemax={100}
    >
      <span style={{ width: `${Math.max(0, Math.min(1, value)) * 100}%` }} />
    </span>
  );
}
export function PageHeader({
  title,
  onBack,
  children,
}: {
  title: string;
  onBack?: () => void;
  children?: ReactNode;
}) {
  return (
    <header className="page-header">
      {onBack && <IconButton icon="arrow_back" label="Back" onClick={onBack} />}
      <h1>{title}</h1>
      <div className="actions">{children}</div>
    </header>
  );
}
export function Section({
  title,
  action,
  onAction,
  note,
  children,
}: {
  title: string;
  action?: string;
  onAction?: () => void;
  note?: string;
  children: ReactNode;
}) {
  return (
    <section className="section">
      <div className="section-head">
        <h2>{title}</h2>
        {action && (
          <Button kind="text" onClick={onAction}>
            {action}
          </Button>
        )}
      </div>
      {children}
      {note && <p className="note">{note}</p>}
    </section>
  );
}
/** Says what will be here and offers the one action that fills it. */
export function Empty({ title, text, action, onAction }: { title: string; text: string; action?: string; onAction?: () => void }) {
  return (
    <div className="empty">
      <h2>{title}</h2>
      <p>{text}</p>
      {action && (
        <Button kind="main" onClick={onAction}>
          {action}
        </Button>
      )}
    </div>
  );
}

/** Android's bottom sheet, in the middle of the window. The browser keeps the focus inside it. */
export function Sheet({
  title,
  onClose,
  children,
  footer,
  wide,
  side,
}: {
  title?: string;
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
  wide?: boolean;
  side?: boolean;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const id = useId();
  useLayoutEffect(() => {
    const element = dialog.current;
    if (element && !element.open) {
      element.showModal();
      element.querySelector('textarea')?.focus();
    }
    return () => element?.close();
  }, []);
  return createPortal(
    <dialog
      ref={dialog}
      className={cx('sheet', wide && 'wide', side && 'side')}
      aria-labelledby={title ? id : undefined}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div className="sheet-body">
        {title && (
          <div className="sheet-head">
            <h2 id={id}>{title}</h2>
            <IconButton icon="close" label="Close" onClick={onClose} />
          </div>
        )}
        <div className="sheet-scroll">{children}</div>
        {footer && <div className="sheet-foot">{footer}</div>}
      </div>
    </dialog>,
    document.body,
  );
}
export function Confirm({
  title,
  text,
  action,
  danger = true,
  onConfirm,
  onClose,
}: {
  title: string;
  text: string;
  action: string;
  danger?: boolean;
  onConfirm: () => void;
  onClose: () => void;
}) {
  return (
    <Sheet
      title={title}
      onClose={onClose}
      footer={
        <>
          <Button kind="text" onClick={onClose}>
            Cancel
          </Button>
          <Button
            kind={danger ? 'danger' : 'main'}
            onClick={() => {
              onClose();
              onConfirm();
            }}
          >
            {action}
          </Button>
        </>
      }
    >
      <p>{text}</p>
    </Sheet>
  );
}

type Anchor = { x: number; y: number; right?: boolean; up?: boolean };
const CloseMenu = createContext<() => void>(() => {});
/** A menu at a button or at the pointer. */
export function Menu({ at, onClose, children }: { at: Anchor; onClose: () => void; children: ReactNode }) {
  const box = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<{ left: number; top: number }>({ left: -9999, top: 0 });
  useLayoutEffect(() => {
    const { offsetWidth: width, offsetHeight: height } = box.current!;
    setPlace({
      left: Math.max(8, Math.min(at.right ? at.x - width : at.x, innerWidth - width - 8)),
      top: Math.max(8, Math.min(at.up ? at.y - height : at.y, innerHeight - height - 8)),
    });
    box.current!.querySelector<HTMLElement>('button')?.focus({ preventScroll: true });
  }, [at]);
  useEffect(() => {
    const before = document.activeElement as HTMLElement | null;
    const away = (event: Event) => {
      if (!box.current?.contains(event.target as Node)) onClose();
    };
    const keys = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.stopPropagation();
        event.preventDefault();
        onClose();
        before?.focus();
      }
      const step = event.key === 'ArrowDown' ? 1 : event.key === 'ArrowUp' ? -1 : 0;
      if (!step) return;
      event.preventDefault();
      const all = [...(box.current?.querySelectorAll<HTMLElement>('button:not(:disabled)') ?? [])];
      all[(all.indexOf(document.activeElement as HTMLElement) + step + all.length) % all.length]?.focus();
    };
    addEventListener('pointerdown', away, true);
    addEventListener('keydown', keys, true);
    addEventListener('blur', onClose);
    return () => {
      removeEventListener('pointerdown', away, true);
      removeEventListener('keydown', keys, true);
      removeEventListener('blur', onClose);
    };
  }, [onClose]);
  // Inside an open sheet the menu has to live in that sheet, or it would lie under it.
  const host = [...document.querySelectorAll('dialog[open]')].at(-1) ?? document.body;
  return createPortal(
    <div ref={box} className="menu" role="menu" style={place}>
      <CloseMenu value={onClose}>{children}</CloseMenu>
    </div>,
    host,
  );
}
export function MenuItem({
  icon,
  children,
  onClick,
  checked,
  danger,
  disabled,
}: {
  icon?: IconName;
  children: ReactNode;
  onClick: () => void;
  checked?: boolean;
  danger?: boolean;
  disabled?: boolean;
}) {
  const close = useContext(CloseMenu);
  return (
    <button
      type="button"
      role="menuitem"
      className={cx(danger && 'danger')}
      disabled={disabled}
      onClick={() => {
        close();
        onClick();
      }}
    >
      {icon && <Icon name={icon} size={20} />}
      <span>{children}</span>
      {checked && <Icon name="check" size={18} />}
    </button>
  );
}
/** A button that opens a menu under itself. */
export function MenuButton({
  icon = 'more_vert',
  label,
  children,
  raised,
  text,
  up,
}: {
  icon?: IconName;
  label: string;
  children: ReactNode;
  raised?: boolean;
  text?: ReactNode;
  up?: boolean;
}) {
  const [at, setAt] = useState<Anchor | null>(null);
  const [close] = useState(() => () => setAt(null));
  const open = (event: React.MouseEvent<HTMLElement>) => {
    event.stopPropagation();
    const box = event.currentTarget.getBoundingClientRect();
    setAt({ x: box.right, y: up ? box.top - 4 : box.bottom + 4, right: true, up });
  };
  return (
    <>
      {text ? (
        <Button kind="text" onClick={open} aria-haspopup="menu" title={label}>
          {text}
          <Icon name="expand_more" size={18} />
        </Button>
      ) : (
        <IconButton icon={icon} label={label} raised={raised} aria-haspopup="menu" onClick={open} />
      )}
      {at && (
        <Menu at={at} onClose={close}>
          {children}
        </Menu>
      )}
    </>
  );
}
export type { Anchor };
export type { IconName };
