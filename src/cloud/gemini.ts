import type { Art, PaletteData } from '../App';

export type AiTags = {
  title: string;
  category: string;
  subcategory: string;
  topic: string;
  difficulty: string;
  theme: string;
  description: string;
};

type TagCorrection = {
  before: { category: string; subcategory: string; topic: string; difficulty: string };
  after: { category: string; subcategory: string; topic: string; difficulty: string };
  updatedAt: number;
};

const CORRECTIONS_KEY = 'colornest.ai.tagCorrections.v1';

function readCorrections(): TagCorrection[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(CORRECTIONS_KEY) || '[]');
    return Array.isArray(parsed) ? (parsed as TagCorrection[]) : [];
  } catch {
    return [];
  }
}

export async function rememberTagCorrection(before: AiTags, after: Art): Promise<void> {
  try {
    const fields = ['category', 'subcategory', 'topic', 'difficulty'] as const;
    const changed = fields.some((k) => (before[k] || '') !== (after[k] || ''));
    if (!changed) return;
    const example: TagCorrection = {
      before: {
        category: before.category,
        subcategory: before.subcategory,
        topic: before.topic,
        difficulty: before.difficulty,
      },
      after: {
        category: after.category,
        subcategory: after.subcategory,
        topic: after.topic,
        difficulty: after.difficulty,
      },
      updatedAt: Date.now(),
    };
    localStorage.setItem(CORRECTIONS_KEY, JSON.stringify([...readCorrections(), example].slice(-60)));
  } catch {
    /* Local learning is optional when browser storage is unavailable. */
  }
}

function correctionGuidance(): string {
  return readCorrections()
    .slice(-15)
    .map(
      (e, i) =>
        `${i + 1}. AI suggested ${e.before.category} / ${e.before.subcategory} / ${e.before.topic} / ${e.before.difficulty}; user corrected it to ${e.after.category} / ${e.after.subcategory} / ${e.after.topic} / ${e.after.difficulty}.`,
    )
    .join('\n');
}

async function imageBase64(blob: Blob): Promise<{ base64: string; mimeType: string }> {
  const mimeType =
    blob.type === 'image/jpeg' || blob.type === 'image/webp' || blob.type === 'image/png' ? blob.type : 'image/png';
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = String(reader.result || '');
      const base64 = result.includes(',') ? result.split(',')[1] : result;
      resolve({ base64, mimeType });
    };
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

export async function tagArtwork(art: Art): Promise<AiTags> {
  const { base64, mimeType } = await imageBase64(art.image);
  const response = await fetch('/api/gemini/tag', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      imageBase64: base64,
      mimeType,
      title: art.title || '',
      learnedGuidance: correctionGuidance(),
    }),
  });
  const payload = (await response.json().catch(() => ({}))) as Partial<AiTags> & { error?: string };
  if (!response.ok) {
    throw new Error(payload.error || `Gemini request failed (${response.status}).`);
  }
  return payload as AiTags;
}

export async function generatePalette(art: Art, style = 'Auto Match'): Promise<PaletteData> {
  const { base64, mimeType } = await imageBase64(art.image);
  const response = await fetch('/api/gemini/palette', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      imageBase64: base64,
      mimeType,
      category: art.category || '',
      theme: art.theme || '',
      style,
    }),
  });
  const payload = (await response.json().catch(() => ({}))) as Partial<PaletteData> & { error?: string };
  if (!response.ok) {
    throw new Error(payload.error || `Gemini palette request failed (${response.status}).`);
  }
  return payload as PaletteData;
}
