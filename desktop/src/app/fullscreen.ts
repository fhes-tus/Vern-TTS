import { useSyncExternalStore } from 'react';
import { getCurrentWindow } from '@tauri-apps/api/window';
import { native } from '../api';
import { fail } from './store';

let full = false;
const listeners = new Set<() => void>();
const set = (next: boolean) => {
  full = next;
  listeners.forEach((one) => one());
};
if (!native) document.addEventListener('fullscreenchange', () => set(!!document.fullscreenElement));
export async function setFullscreen(next: boolean) {
  if (next === full) return;
  try {
    if (native) {
      await getCurrentWindow().setFullscreen(next);
      set(next);
    } else if (next) await document.documentElement.requestFullscreen();
    else await document.exitFullscreen();
  } catch (reason) {
    fail(reason);
  }
}
export const toggleFullscreen = () => setFullscreen(!full);
export const useFullscreen = () => useSyncExternalStore((changed) => (listeners.add(changed), () => void listeners.delete(changed)), () => full);
