import { readPsd, writePsd } from 'ag-psd';

const PSD_MIME = 'image/vnd.adobe.photoshop';

function makeCanvas(width: number, height: number): HTMLCanvasElement {
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  return canvas;
}

type ExtractedLineArt = { width: number; height: number; lineCanvas: HTMLCanvasElement };

async function extractLineArt(source: Blob): Promise<ExtractedLineArt> {
  const bitmap = await createImageBitmap(source);
  try {
    const width = bitmap.width;
    const height = bitmap.height;
    if (!width || !height || width * height > 80_000_000) {
      throw new Error('This image is too large to convert for an art program.');
    }

    const sourceCanvas = makeCanvas(width, height);
    const sourceContext = sourceCanvas.getContext('2d', { willReadFrequently: true });
    if (!sourceContext) throw new Error('Could not prepare the artwork for export.');
    sourceContext.drawImage(bitmap, 0, 0);
    const pixels = sourceContext.getImageData(0, 0, width, height);

    const lineCanvas = makeCanvas(width, height);
    const lineContext = lineCanvas.getContext('2d');
    if (!lineContext) throw new Error('Could not create the transparent line-art image.');
    const linePixels = lineContext.createImageData(width, height);
    const src = pixels.data;
    const dst = linePixels.data;

    // Remove neutral paper while preserving colored details. Grayscale pixels
    // become black ink with smooth alpha; bright colored pixels remain colored.
    const paperCutoff = 200;
    const inkCutoff = 80;
    const neutralChroma = 38;
    for (let i = 0; i < src.length; i += 4) {
      const rawR = src[i], rawG = src[i + 1], rawB = src[i + 2];
      const sourceAlpha = src[i + 3];
      if (sourceAlpha === 0) {
        dst[i] = dst[i + 1] = dst[i + 2] = dst[i + 3] = 0;
        continue;
      }
      const minChannel = Math.min(rawR, rawG, rawB);
      const maxChannel = Math.max(rawR, rawG, rawB);
      if (maxChannel - minChannel > neutralChroma) {
        dst[i] = rawR; dst[i + 1] = rawG; dst[i + 2] = rawB; dst[i + 3] = sourceAlpha;
        continue;
      }
      const effectiveR = (rawR * sourceAlpha + 255 * (255 - sourceAlpha)) / 255;
      const effectiveG = (rawG * sourceAlpha + 255 * (255 - sourceAlpha)) / 255;
      const effectiveB = (rawB * sourceAlpha + 255 * (255 - sourceAlpha)) / 255;
      const luminance = 0.299 * effectiveR + 0.587 * effectiveG + 0.114 * effectiveB;
      if (luminance >= paperCutoff) {
        dst[i] = dst[i + 1] = dst[i + 2] = dst[i + 3] = 0;
      } else if (luminance <= inkCutoff) {
        dst[i] = rawR; dst[i + 1] = rawG; dst[i + 2] = rawB; dst[i + 3] = sourceAlpha;
      } else {
        const coverage = (paperCutoff - luminance) / (paperCutoff - inkCutoff);
        const alpha = Math.round(coverage * sourceAlpha);
        dst[i] = Math.max(0, Math.min(255, Math.round((effectiveR - 255 * (1 - coverage)) / coverage)));
        dst[i + 1] = Math.max(0, Math.min(255, Math.round((effectiveG - 255 * (1 - coverage)) / coverage)));
        dst[i + 2] = Math.max(0, Math.min(255, Math.round((effectiveB - 255 * (1 - coverage)) / coverage)));
        dst[i + 3] = alpha;
      }
    }
    lineContext.putImageData(linePixels, 0, 0);
    return { width, height, lineCanvas };
  } finally {
    bitmap.close();
  }
}

type ExtractedArtwork = { width: number; height: number; artCanvas: HTMLCanvasElement };

async function extractArtworkPreservingColor(source: Blob): Promise<ExtractedArtwork> {
  const bitmap = await createImageBitmap(source);
  try {
    const width = bitmap.width, height = bitmap.height;
    if (!width || !height || width * height > 80_000_000) {
      throw new Error('This image is too large to convert for an art program.');
    }
    const sourceCanvas = makeCanvas(width, height);
    const sourceContext = sourceCanvas.getContext('2d', { willReadFrequently: true });
    if (!sourceContext) throw new Error('Could not prepare the artwork for export.');
    sourceContext.drawImage(bitmap, 0, 0);
    const sourcePixels = sourceContext.getImageData(0, 0, width, height).data;
    const artCanvas = makeCanvas(width, height);
    const artContext = artCanvas.getContext('2d');
    if (!artContext) throw new Error('Could not create the transparent artwork layer.');
    const output = artContext.createImageData(width, height);
    const dst = output.data;
    const paperCutoff = 200, inkCutoff = 80, neutralChroma = 38;
    for (let i = 0; i < sourcePixels.length; i += 4) {
      const r = sourcePixels[i], g = sourcePixels[i + 1], b = sourcePixels[i + 2], a = sourcePixels[i + 3];
      if (a === 0) continue;
      const minChannel = Math.min(r, g, b), maxChannel = Math.max(r, g, b);
      if (maxChannel - minChannel > neutralChroma) {
        dst[i] = r; dst[i + 1] = g; dst[i + 2] = b; dst[i + 3] = a;
        continue;
      }
      const effectiveR = (r * a + 255 * (255 - a)) / 255;
      const effectiveG = (g * a + 255 * (255 - a)) / 255;
      const effectiveB = (b * a + 255 * (255 - a)) / 255;
      const luminance = 0.299 * effectiveR + 0.587 * effectiveG + 0.114 * effectiveB;
      if (luminance >= paperCutoff) continue;
      if (luminance <= inkCutoff) {
        dst[i] = r; dst[i + 1] = g; dst[i + 2] = b; dst[i + 3] = a;
        continue;
      }
      const coverage = (paperCutoff - luminance) / (paperCutoff - inkCutoff);
      dst[i] = Math.max(0, Math.min(255, Math.round((effectiveR - 255 * (1 - coverage)) / coverage)));
      dst[i + 1] = Math.max(0, Math.min(255, Math.round((effectiveG - 255 * (1 - coverage)) / coverage)));
      dst[i + 2] = Math.max(0, Math.min(255, Math.round((effectiveB - 255 * (1 - coverage)) / coverage)));
      dst[i + 3] = Math.round(coverage * a);
    }
    artContext.putImageData(output, 0, 0);
    return { width, height, artCanvas };
  } finally {
    bitmap.close();
  }
}

/** Builds a PSD for a colored User Gallery copy without flattening its original colors. */
export async function createArtworkPsd(source: Blob): Promise<Blob> {
  const { width, height, artCanvas } = await extractArtworkPreservingColor(source);
  const blankCanvas = makeCanvas(width, height);
  const whiteCanvas = makeCanvas(width, height);
  const whiteContext = whiteCanvas.getContext('2d');
  if (!whiteContext) throw new Error('Could not create the white background layer.');
  whiteContext.fillStyle = '#ffffff';
  whiteContext.fillRect(0, 0, width, height);
  const compositeCanvas = makeCanvas(width, height);
  const compositeContext = compositeCanvas.getContext('2d');
  if (!compositeContext) throw new Error('Could not create the PSD preview.');
  compositeContext.drawImage(whiteCanvas, 0, 0);
  compositeContext.drawImage(artCanvas, 0, 0);
  const buffer = writePsd({
    width, height, canvas: compositeCanvas,
    children: [
      { name: 'Colored Artwork', canvas: artCanvas, blendMode: 'multiply' },
      { name: 'Blank Coloring Layer', canvas: blankCanvas },
      { name: 'White Background', canvas: whiteCanvas }
    ]
  }, { generateThumbnail: true, noBackground: true });
  return new Blob([buffer], { type: PSD_MIME });
}

/** Exports a colored copy with neutral paper removed and its original colors retained. */
export async function createTransparentArtworkPng(source: Blob): Promise<Blob> {
  const { artCanvas } = await extractArtworkPreservingColor(source);
  return await new Promise<Blob>((resolve, reject) => {
    artCanvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('Could not encode the transparent artwork PNG.')), 'image/png');
  });
}

/** Creates a PNG with transparent paper for art programs. */
export async function createTransparentLineArtPng(source: Blob): Promise<Blob> {
  const { lineCanvas } = await extractLineArt(source);
  return await new Promise<Blob>((resolve, reject) => {
    lineCanvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('Could not encode the transparent PNG.')), 'image/png');
  });
}

/**
 * Builds a layered coloring-page PSD:
 * top: grayscale line art with transparent paper and retained colored details
 * middle: empty transparent coloring layer
 * bottom: solid white background
 */
export async function createColoringPsd(source: Blob): Promise<Blob> {
  const { width, height, lineCanvas } = await extractLineArt(source);
  const blankCanvas = makeCanvas(width, height);
  const whiteCanvas = makeCanvas(width, height);
  const whiteContext = whiteCanvas.getContext('2d');
  if (!whiteContext) throw new Error('Could not create the white background layer.');
  whiteContext.fillStyle = '#ffffff';
  whiteContext.fillRect(0, 0, width, height);

  const compositeCanvas = makeCanvas(width, height);
  const compositeContext = compositeCanvas.getContext('2d');
  if (!compositeContext) throw new Error('Could not create the PSD preview.');
  compositeContext.drawImage(whiteCanvas, 0, 0);
  compositeContext.drawImage(lineCanvas, 0, 0);

  const buffer = writePsd({
    width,
    height,
    canvas: compositeCanvas,
    children: [
      { name: 'Line Art', canvas: lineCanvas, blendMode: 'multiply' },
      { name: 'Blank Coloring Layer', canvas: blankCanvas },
      { name: 'White Background', canvas: whiteCanvas }
    ]
  }, { generateThumbnail: true, noBackground: true });

  return new Blob([buffer], { type: PSD_MIME });
}

/** Rebuilds the in-memory library preview from the PSD composite. */
export async function createPsdPreview(source: Blob): Promise<Blob> {
  const document = readPsd(await source.arrayBuffer());
  const canvas = document.canvas;
  if (!canvas) throw new Error('This PSD does not contain a preview composite.');
  return await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('Could not render the PSD preview.')), 'image/png');
  });
}

/** Extracts a transparent PNG from a layered ColorNest PSD, preferring the top artwork layer. */
export async function extractTransparentPngFromPsd(source: Blob): Promise<Blob> {
  const document = readPsd(await source.arrayBuffer());
  const topLayer = document.children?.find(
    layer => (layer.name === 'Line Art' || layer.name === 'Colored Artwork') && layer.canvas,
  );
  if (topLayer?.canvas) {
    return await new Promise<Blob>((resolve, reject) => {
      topLayer.canvas!.toBlob(
        blob => blob ? resolve(blob) : reject(new Error('Could not encode the transparent layer PNG.')),
        'image/png',
      );
    });
  }
  const canvas = document.canvas;
  if (!canvas) throw new Error('This PSD does not contain a readable image.');
  const fallbackBlob = await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('Could not render the PSD image.')), 'image/png');
  });
  return createTransparentLineArtPng(fallbackBlob);
}

/** Returns true when at least 4% of sampled pixels are opaque white or near-white paper. */
export async function hasOpaqueWhiteBackground(source: Blob): Promise<boolean> {
  const bitmap = await createImageBitmap(source);
  try {
    const width = bitmap.width;
    const height = bitmap.height;
    if (!width || !height) return false;
    const sampleW = Math.min(64, width);
    const sampleH = Math.min(64, height);
    const canvas = makeCanvas(sampleW, sampleH);
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return false;
    ctx.drawImage(bitmap, 0, 0, sampleW, sampleH);
    const data = ctx.getImageData(0, 0, sampleW, sampleH).data;
    const total = sampleW * sampleH;
    let opaqueNearWhite = 0;
    for (let i = 0; i < data.length; i += 4) {
      const a = data[i + 3];
      if (a >= 200) {
        const r = data[i];
        const g = data[i + 1];
        const b = data[i + 2];
        const minC = Math.min(r, g, b);
        const maxC = Math.max(r, g, b);
        const chroma = maxC - minC;
        const luma = 0.299 * r + 0.587 * g + 0.114 * b;
        if (chroma <= 38 && luma >= 200) {
          opaqueNearWhite++;
        }
      }
    }
    return opaqueNearWhite * 100 >= total * 4;
  } finally {
    bitmap.close();
  }
}

/** Ensures any image blob is stored as a PNG with white/near-white backgrounds stripped to transparent. */
export async function ensureTransparentPng(source: Blob, preserveColor = false): Promise<Blob> {
  const needsStrip = await hasOpaqueWhiteBackground(source);
  if (!needsStrip && source.type === 'image/png') {
    return source;
  }
  return preserveColor ? createTransparentArtworkPng(source) : createTransparentLineArtPng(source);
}

