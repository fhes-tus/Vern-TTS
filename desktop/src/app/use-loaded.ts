import { useEffect, useState } from 'react';
import { fail } from './store';

/** Reads something once for these dependencies; what came last stays until the next answer. */
export function useLoaded<T>(read: () => Promise<T>, dependencies: unknown[]): T | undefined {
  const [value, setValue] = useState<T>();
  useEffect(() => {
    let live = true;
    read().then((found) => live && setValue(found)).catch((reason) => live && fail(reason));
    return () => {
      live = false;
    };
     
  }, dependencies);
  return value;
}
