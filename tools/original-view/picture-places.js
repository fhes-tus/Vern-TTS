
// Vern: a worker sends the places of the pictures with the page it drew.
(() => {
  const post = self.postMessage.bind(self);
  self.postMessage = (message, ...rest) => {
    const pictures = message?.bitmap && picturesOn(message.bitmap);
    post(pictures?.length ? { ...message, pictures } : message, ...rest);
  };
})();
