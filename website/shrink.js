// Makes pictures as small as a phone needs, in the browser. Drawing them again also drops what a camera wrote into them, such as the place.

/** A taller page becomes several, as phones can't open endless ones. */
const TALLEST = 4000;

/** Which parts of a picture become pages, and how large each is. */
export function pieces(width, height, widest) {
  const scale = Math.min(1, widest / width), tall = height * scale, parts = Math.ceil(tall / TALLEST);
  return Array.from({ length: parts }, (_, at) => {
    const from = Math.floor((height * at) / parts), take = Math.floor((height * (at + 1)) / parts) - from;
    return { from, take, width: Math.max(1, Math.round(width * scale)), height: Math.min(TALLEST, Math.max(1, Math.round(take * scale))) };
  });
}

const packed = (canvas, type, quality) => new Promise((done) => { canvas.toBlob(done, type, quality); });
/** Safari can't write WebP and gives a PNG instead. */
async function write(canvas, quality) {
  const small = await packed(canvas, "image/webp", quality);
  return small?.type === "image/webp" ? small : packed(canvas, "image/jpeg", quality);
}

/** @return the pages that this picture becomes, usually one. Fails for what the browser can't open. */
export async function shrink(blob, { widest = 1440, quality = 0.85, whole = false } = {}) {
  let picture;
  try { picture = await createImageBitmap(blob); } catch { throw new Error("picture"); }
  try {
    const all = whole ? [{ from: 0, take: picture.height, width: Math.round(picture.width * Math.min(1, widest / picture.width)), height: Math.round(picture.height * Math.min(1, widest / picture.width)) }] : pieces(picture.width, picture.height, widest), made = [];
    for (const { from, take, width, height } of all) {
      const canvas = Object.assign(document.createElement("canvas"), { width, height }), pen = canvas.getContext("2d");
      // See-through parts would turn black in a JPEG.
      pen.fillStyle = "#fff";
      pen.fillRect(0, 0, width, height);
      pen.imageSmoothingQuality = "high";
      pen.drawImage(picture, 0, from, picture.width, take, 0, 0, width, height);
      const page = await write(canvas, quality);
      canvas.width = canvas.height = 0;
      if (!page) throw new Error("picture");
      made.push(page);
    }
    return made;
  } finally { picture.close(); }
}
