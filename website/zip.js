// Opens a CBZ or ZIP file in the browser, so that authors don't have to unpack it. Only pictures come out of it.

const PICTURE = /\.(jpe?g|png|webp|avif|gif|bmp)$/i, MOST = 2000, LARGEST = 60e6;
const order = new Intl.Collator("en", { numeric: true, sensitivity: "base" });
/** 2 comes before 10. */
export const inOrder = (a, b) => order.compare(a, b);
export const isPicture = (name) => PICTURE.test(name) && !name.startsWith(".");
const bad = () => new Error("zip");

/** What a file says it has unpacked to, and not a byte more, as a small file can hide a huge one. */
async function unpack(packed, size) {
  const parts = [], reader = packed.stream().pipeThrough(new DecompressionStream("deflate-raw")).getReader();
  let got = 0;
  for (;;) {
    const { done, value } = await reader.read().catch(() => { throw bad(); });
    if (done) break;
    got += value.length;
    if (got > size) { reader.cancel().catch(() => {}); throw bad(); }
    parts.push(value);
  }
  if (got !== size) throw bad();
  return new Blob(parts);
}

/** @return the pictures in it: their name, and how to open each. Only what is opened is unpacked. */
export async function unzip(file) {
  // The list is at the end, in front of a comment that can have any text.
  const from = Math.max(0, file.size - 65_557), end = new DataView(await file.slice(from).arrayBuffer());
  let at = end.byteLength - 22;
  while (at >= 0 && end.getUint32(at, true) !== 0x06054b50) at--;
  if (at < 0) throw bad();
  const count = end.getUint16(at + 10, true), size = end.getUint32(at + 12, true), start = end.getUint32(at + 16, true);
  if (!count || count > MOST || start + size > from + at) throw bad();
  const list = new DataView(await file.slice(start, start + size).arrayBuffer()), found = [];
  for (let n = 0, here = 0; n < count; n++) {
    if (here + 46 > list.byteLength || list.getUint32(here, true) !== 0x02014b50) throw bad();
    const [kind, packed, whole, long] = [list.getUint16(here + 10, true), list.getUint32(here + 20, true), list.getUint32(here + 24, true), list.getUint16(here + 28, true)];
    const path = new TextDecoder().decode(new Uint8Array(list.buffer, here + 46, Math.min(long, list.byteLength - here - 46))), name = path.split("/").pop(), place = list.getUint32(here + 42, true);
    here += 46 + long + list.getUint16(here + 30, true) + list.getUint16(here + 32, true);
    if (!isPicture(name) || path.startsWith("__MACOSX/")) continue;
    found.push({ path, name, open: async () => {
      const head = new DataView(await file.slice(place, place + 30).arrayBuffer());
      if (head.byteLength < 30 || head.getUint32(0, true) !== 0x04034b50 || whole > LARGEST || ![0, 8].includes(kind)) throw bad();
      const first = place + 30 + head.getUint16(26, true) + head.getUint16(28, true), data = file.slice(first, first + packed);
      return kind ? unpack(data, whole) : data;
    } });
  }
  if (!found.length) throw bad();
  return found.sort((a, b) => inOrder(a.path, b.path)).map(({ name, open }) => ({ name, open }));
}
