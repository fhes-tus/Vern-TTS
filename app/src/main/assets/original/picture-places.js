// Loaded before the renderer: by the page, and by build.mjs in front of the renderer's worker.
(() => {
  // Tells where a drawn slide or page holds pictures, so that dark tones can leave them alone.
  const found = new WeakMap(); // canvas or drawn bitmap -> places from 0 to 1
  const brush = OffscreenCanvasRenderingContext2D.prototype, { drawImage, fillRect } = brush, { transferToImageBitmap } = OffscreenCanvas.prototype;
  brush.drawImage = function (image, ...at) {
    drawImage.call(this, image, ...at);
    if (this.globalAlpha < 0.5) return; // a watermark behind the text
    // A canvas counts only when a picture was drawn on it before (effects, crops).
    if (image instanceof OffscreenCanvas && !found.get(image)?.length) return;
    const [x, y, w = image.width, h = image.height] = at.length > 4 ? at.slice(4) : at, turn = this.getTransform(), { width, height } = this.canvas;
    const corners = [[x, y], [x + w, y], [x, y + h], [x + w, y + h]].map(([x, y]) => turn.transformPoint({ x, y }));
    const side = (name, size) => corners.map((corner) => Math.min(1, Math.max(0, corner[name] / size)));
    const across = side('x', width), down = side('y', height), box = [Math.min(...across), Math.min(...down), Math.max(...across), Math.max(...down)];
    if (box[2] <= box[0] || box[3] <= box[1]) return;
    if (!found.has(this.canvas)) found.set(this.canvas, []);
    found.get(this.canvas).push(box);
  };
  // Formulas are pictures filled with the colour of the text: they go dark with it.
  brush.fillRect = function (...at) {
    if (this.globalCompositeOperation === 'source-in') found.delete(this.canvas);
    fillRect.apply(this, at);
  };
  OffscreenCanvas.prototype.transferToImageBitmap = function () {
    const places = found.get(this), bitmap = transferToImageBitmap.call(this);
    found.delete(this);
    if (places) found.set(bitmap, places);
    return bitmap;
  };
  globalThis.picturesOn = (bitmap) => found.get(bitmap) ?? [];

  // Bullets of Symbol and Wingdings have codes of their own, which are empty boxes on a phone without those fonts.
  const bullets = { '\uF06C': '●', '\uF06E': '■', '\uF06F': '□', '\uF071': '❑', '\uF072': '❒', '\uF075': '◆', '\uF076': '❖', '\uF09F': '•', '\uF0A1': '○', '\uF0A7': '▪', '\uF0A8': '◻',
    '\uF0D8': '➢', '\uF0E0': '→', '\uF0E8': '➔', '\uF0FB': '✗', '\uF0FC': '✓', '\uF0FE': '☑' };
  const { fillText } = brush;
  brush.fillText = function (text, ...at) { fillText.call(this, String(text).replace(/[\uF020-\uF0FF]/g, (sign) => bullets[sign] ?? '•'), ...at); };
})();
