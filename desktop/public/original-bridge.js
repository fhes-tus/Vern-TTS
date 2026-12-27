// Lets the renderer of Vern Android run in a frame: its answers go to the window around it, and the book comes from there.
globalThis.Vern = { say: (message) => parent.postMessage({ vern: message }, location.origin) };
const load = globalThis.fetch.bind(globalThis);
globalThis.fetch = (address, ...more) => (address === '/book' ? Promise.resolve(new Response(globalThis.bookBytes)) : load(address, ...more));
