// What a picture says about itself in its first bytes. Only what readers' phones can show gets in: PNG, JPEG and WebP that doesn't move.

const text = (data, from, length) => String.fromCharCode(...data.subarray(from, from + length));

function jpeg(data, view) {
  for (let at = 2; at + 9 <= data.length && data[at] === 0xff;) {
    const mark = data[at + 1], length = view.getUint16(at + 2);
    // The sizes are in the first frame. 0xc4, 0xc8 and 0xcc look like one and aren't.
    if (mark >= 0xc0 && mark <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(mark)) return [view.getUint16(at + 7), view.getUint16(at + 5)];
    if (length < 2) return null;
    at += 2 + length;
  }
  return null;
}

function webp(data, view) {
  const kind = text(data, 12, 4), three = (at) => view.getUint16(at, true) | (data[at + 2] << 16);
  if (kind === "VP8 " && text(data, 23, 3) === "\x9d\x01\x2a") return [view.getUint16(26, true) & 0x3fff, view.getUint16(28, true) & 0x3fff];
  if (kind === "VP8L" && data[20] === 0x2f) { const bits = view.getUint32(21, true); return [(bits & 0x3fff) + 1, ((bits >>> 14) & 0x3fff) + 1]; }
  return kind === "VP8X" && !(data[20] & 2) ? [three(24) + 1, three(27) + 1] : null;
}

/** @return its type and size, or null for anything that isn't a picture. */
export function kindOf(data) {
  if (data.length < 20) return null;
  const view = new DataView(data.buffer, data.byteOffset, data.length);
  let type, size;
  if (text(data, 0, 8) === "\x89PNG\r\n\x1a\n" && text(data, 12, 4) === "IHDR" && data.length >= 24) [type, size] = ["image/png", [view.getUint32(16), view.getUint32(20)]];
  else if (data[0] === 0xff && data[1] === 0xd8) [type, size] = ["image/jpeg", jpeg(data, view)];
  else if (text(data, 0, 4) === "RIFF" && text(data, 8, 4) === "WEBP" && data.length >= 30) [type, size] = ["image/webp", webp(data, view)];
  return size?.[0] && size[1] ? { type, width: size[0], height: size[1] } : null;
}
