/**
 * Reading product barcodes (EAN-13/8, UPC) from camera frames: the browser's own BarcodeDetector where it has one
 * (Chrome on Android), else zxing-wasm, loaded only when needed and served from this site (no CDN).
 */
type Read = (frame: HTMLVideoElement | HTMLCanvasElement) => Promise<string | null>;

interface NativeDetector {
  detect(source: CanvasImageSource): Promise<{ rawValue: string }[]>;
}
declare global {
  interface Window {
    BarcodeDetector?: {
      new (options: { formats: string[] }): NativeDetector;
      getSupportedFormats(): Promise<string[]>;
    };
  }
}

const NATIVE = ["ean_13", "ean_8", "upc_a", "upc_e"];

/** A product code: 8, 12 or 13 digits with a correct check digit. */
export function validCode(code: string): boolean {
  if (!/^(\d{8}|\d{12,14})$/.test(code)) return false;
  const digits = code.split("").map(Number);
  const check = digits.pop()!;
  const sum = digits.reverse().reduce((s, d, i) => s + d * (i % 2 === 0 ? 3 : 1), 0);
  return (10 - (sum % 10)) % 10 === check;
}

let reader: Promise<Read> | null = null;

export function barcodeReader(): Promise<Read> {
  reader ??= make().catch((e) => {
    reader = null;
    throw e;
  });
  return reader;
}

async function make(): Promise<Read> {
  const Native = window.BarcodeDetector;
  if (Native) {
    try {
      const formats = (await Native.getSupportedFormats()).filter((f) => NATIVE.includes(f));
      if (formats.length > 0) {
        const d = new Native({ formats });
        return async (frame) => (await d.detect(frame)).map((r) => r.rawValue).find(validCode) ?? null;
      }
    } catch {
      /* fall through to zxing */
    }
  }
  const [{ prepareZXingModule, readBarcodes }, { default: wasm }] = await Promise.all([
    import("zxing-wasm/reader"),
    import("zxing-wasm/reader/zxing_reader.wasm?url"),
  ]);
  prepareZXingModule({ overrides: { locateFile: (path: string, prefix: string) => (path.endsWith(".wasm") ? wasm : prefix + path) } });
  const canvas = document.createElement("canvas");
  const ctx = canvas.getContext("2d", { willReadFrequently: true })!;
  return async (frame) => {
    const w = frame instanceof HTMLVideoElement ? frame.videoWidth : frame.width;
    const h = frame instanceof HTMLVideoElement ? frame.videoHeight : frame.height;
    if (!w || !h) return null;
    const scale = Math.min(1, 1280 / Math.max(w, h));
    canvas.width = Math.round(w * scale);
    canvas.height = Math.round(h * scale);
    ctx.drawImage(frame, 0, 0, canvas.width, canvas.height);
    const found = await readBarcodes(ctx.getImageData(0, 0, canvas.width, canvas.height), {
      formats: ["EAN13", "EAN8", "UPCA", "UPCE"],
      tryHarder: true,
      maxNumberOfSymbols: 1,
    });
    return found.map((r) => r.text).find(validCode) ?? null;
  };
}
