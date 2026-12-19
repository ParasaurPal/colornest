import express from 'express';
import type { NextFunction, Request, Response } from 'express';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { GoogleGenAI } from '@google/genai';
import { categoryTaxonomy } from './src/categoryTaxonomy.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || 3000;
const HOST = '0.0.0.0';
const MAX_BASE64_BYTES = 12 * 1024 * 1024;
const ALLOWED_MIME_TYPES = new Set(['image/png', 'image/jpeg', 'image/webp']);
const VALID_DIFFICULTIES = new Set(['Easy', 'Medium', 'Intricate']);
const HEX_COLOR_REGEX = /^#[0-9a-f]{6}$/i;

const taxonomyNodes = categoryTaxonomy.filter((category) => category.name !== 'User Gallery');
const validCategories = taxonomyNodes.map((category) => category.name);
const taxonomyPrompt = taxonomyNodes
  .map(
    (category) =>
      `${category.name}: ${category.subcategories
        .map((sub) => sub.name + (sub.topics.length ? ` [${sub.topics.join(', ')}]` : ''))
        .join('; ')}`,
  )
  .join('\n');

let aiClient: GoogleGenAI | null = null;
function getAiClient(): GoogleGenAI | null {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) return null;
  if (!aiClient) {
    aiClient = new GoogleGenAI({
      apiKey,
      httpOptions: { headers: { 'User-Agent': 'aistudio-build' } },
    });
  }
  return aiClient;
}

function mapGeminiError(error: unknown): { status: number; message: string } {
  const raw = error instanceof Error ? error.message : String(error);
  const lower = raw.toLowerCase();
  if (lower.includes('api_key_invalid') || lower.includes('permission_denied') || lower.includes('403')) {
    return {
      status: 403,
      message: 'Gemini API access was rejected. Check GEMINI_API_KEY in Settings > Secrets.',
    };
  }
  if (lower.includes('resource_exhausted') || lower.includes('429') || lower.includes('quota')) {
    return {
      status: 429,
      message: 'Gemini API quota reached. Please wait a moment and try again.',
    };
  }
  if (lower.includes('not_found') || lower.includes('404')) {
    return {
      status: 404,
      message: 'The configured Gemini model was not found.',
    };
  }
  return {
    status: 502,
    message: raw || 'Gemini request failed.',
  };
}

function validateImagePayload(body: Record<string, unknown>): { data: string; mimeType: string } | { error: string } {
  const data = typeof body.imageBase64 === 'string' ? body.imageBase64.trim() : '';
  const mimeTypeRaw = typeof body.mimeType === 'string' ? body.mimeType.trim().toLowerCase() : 'image/png';
  const mimeType = ALLOWED_MIME_TYPES.has(mimeTypeRaw) ? mimeTypeRaw : 'image/png';

  if (!data) {
    return { error: 'Missing artwork image data.' };
  }
  if (data.length > MAX_BASE64_BYTES) {
    return { error: 'Artwork image is too large for Gemini analysis.' };
  }
  return { data, mimeType };
}

const app = express();
app.use(express.json({ limit: '15mb' }));

app.post('/api/gemini/tag', async (req: Request, res: Response) => {
  const ai = getAiClient();
  if (!ai) {
    res.status(503).json({
      error: 'Gemini is not configured on the server. Add GEMINI_API_KEY in Settings > Secrets.',
    });
    return;
  }

  const body = (req.body && typeof req.body === 'object' ? req.body : {}) as Record<string, unknown>;
  const image = validateImagePayload(body);
  if ('error' in image) {
    res.status(400).json({ error: image.error });
    return;
  }

  const title = typeof body.title === 'string' ? body.title.slice(0, 200) : '';
  const learned = typeof body.learnedGuidance === 'string' ? body.learnedGuidance.slice(0, 4000) : '';

  const prompt = [
    'Analyze this coloring-page line-art image and return JSON with title, category, subcategory, topic, difficulty, theme, and description.',
    `Category must be exactly one of: ${validCategories.join('; ')}.`,
    'Use only the exact subcategory and topic hierarchy below; topic must be an exact listed topic or an empty string when none applies.',
    taxonomyPrompt,
    'Difficulty must be Easy, Medium, or Intricate.',
    `Existing title: ${title}.`,
    learned
      ? `User correction examples (learn these preferences; apply only when relevant):\n${learned}\nUse correction examples as guidance only when relevant; never force an unrelated correction.`
      : '',
  ]
    .filter(Boolean)
    .join('\n');

  try {
    const interaction = await ai.interactions.create({
      model: 'gemini-helium',
      system_instruction:
        'You are a precise coloring-page archivist. Classify line-art illustrations strictly using the provided taxonomy hierarchy.',
      input: [
        {
          type: 'image',
          mime_type: image.mimeType,
          data: image.data,
        },
        {
          type: 'text',
          text: prompt,
        },
      ],
      response_format: {
        type: 'text',
        mime_type: 'application/json',
        schema: {
          type: 'object',
          properties: {
            title: { type: 'string', description: 'Concise, descriptive title for this coloring page.' },
            category: { type: 'string', description: 'Exact top-level category name from the taxonomy.' },
            subcategory: { type: 'string', description: 'Exact subcategory name under the chosen category.' },
            topic: { type: 'string', description: 'Exact topic under the chosen subcategory, or empty string.' },
            difficulty: { type: 'string', enum: ['Easy', 'Medium', 'Intricate'] },
            theme: { type: 'string', description: 'Overall mood or aesthetic theme.' },
            description: { type: 'string', description: 'Short 1-sentence description of the illustration.' },
          },
          required: ['title', 'category', 'subcategory', 'topic', 'difficulty', 'theme', 'description'],
        },
      },
      store: false,
    });

    const rawText = interaction.output_text?.trim() ?? '';
    if (!rawText) {
      res.status(502).json({ error: 'Gemini returned an empty response. Try again.' });
      return;
    }

    let parsed: Record<string, unknown>;
    try {
      parsed = JSON.parse(rawText) as Record<string, unknown>;
    } catch {
      res.status(502).json({ error: 'Gemini returned an unreadable response. Try again.' });
      return;
    }

    const rawCategory = typeof parsed.category === 'string' ? parsed.category : '';
    const rawSubcategory = typeof parsed.subcategory === 'string' ? parsed.subcategory : '';
    const rawTopic = typeof parsed.topic === 'string' ? parsed.topic : '';
    const rawDifficulty = typeof parsed.difficulty === 'string' ? parsed.difficulty : '';

    const matchedCategory = taxonomyNodes.find((item) => item.name === rawCategory);
    const matchedSubcategory = matchedCategory?.subcategories.find((item) => item.name === rawSubcategory);
    if (!matchedCategory || !matchedSubcategory || !VALID_DIFFICULTIES.has(rawDifficulty)) {
      res.status(502).json({ error: 'Gemini returned tags outside the ColorNest taxonomy. Try again.' });
      return;
    }

    res.json({
      title: typeof parsed.title === 'string' && parsed.title.trim() ? parsed.title.trim() : title || 'Untitled Page',
      category: matchedCategory.name,
      subcategory: matchedSubcategory.name,
      topic: matchedSubcategory.topics.includes(rawTopic) ? rawTopic : '',
      difficulty: rawDifficulty,
      theme: typeof parsed.theme === 'string' && parsed.theme.trim() ? parsed.theme.trim() : 'Creative',
      description:
        typeof parsed.description === 'string' && parsed.description.trim()
          ? parsed.description.trim()
          : 'A coloring book illustration page.',
    });
  } catch (error) {
    const mapped = mapGeminiError(error);
    res.status(mapped.status).json({ error: mapped.message });
  }
});

app.post('/api/gemini/palette', async (req: Request, res: Response) => {
  const ai = getAiClient();
  if (!ai) {
    res.status(503).json({
      error: 'Gemini is not configured on the server. Add GEMINI_API_KEY in Settings > Secrets.',
    });
    return;
  }

  const body = (req.body && typeof req.body === 'object' ? req.body : {}) as Record<string, unknown>;
  const image = validateImagePayload(body);
  if ('error' in image) {
    res.status(400).json({ error: image.error });
    return;
  }

  const style = typeof body.style === 'string' && body.style.trim() ? body.style.trim().slice(0, 80) : 'Auto Match';
  const category = typeof body.category === 'string' ? body.category.slice(0, 120) : '';
  const theme = typeof body.theme === 'string' ? body.theme.slice(0, 120) : '';

  const prompt = `Create a practical five-color coloring palette inspired by this page. Palette style preference: ${style}. Respect this style while keeping the colors usable for the actual subjects. Return JSON with name, mood, tip, and exactly five colors. Each color must have name, hex (#RRGGBB), and role. Context category: ${category}; theme: ${theme}.`;

  try {
    const interaction = await ai.interactions.create({
      model: 'gemini-helium',
      system_instruction:
        'You are an expert colorist designing harmonious five-color palettes for coloring book pages with balanced lights, midtones, and rich accents.',
      input: [
        {
          type: 'image',
          mime_type: image.mimeType,
          data: image.data,
        },
        {
          type: 'text',
          text: prompt,
        },
      ],
      response_format: {
        type: 'text',
        mime_type: 'application/json',
        schema: {
          type: 'object',
          properties: {
            name: { type: 'string', description: 'Creative name for this five-color palette.' },
            mood: { type: 'string', description: 'Short 2-4 word mood summary.' },
            tip: { type: 'string', description: 'Practical 1-sentence blending or shading tip.' },
            colors: {
              type: 'array',
              items: {
                type: 'object',
                properties: {
                  name: { type: 'string', description: 'Evocative color name.' },
                  hex: { type: 'string', description: '6-digit hex color code (#RRGGBB).' },
                  role: { type: 'string', description: 'Where to apply this color on the illustration.' },
                },
                required: ['name', 'hex', 'role'],
              },
              description: 'Exactly five harmonious colors.',
            },
          },
          required: ['name', 'mood', 'tip', 'colors'],
        },
      },
      store: false,
    });

    const rawText = interaction.output_text?.trim() ?? '';
    if (!rawText) {
      res.status(502).json({ error: 'Gemini returned an empty palette response. Try again.' });
      return;
    }

    let parsed: {
      name?: unknown;
      mood?: unknown;
      tip?: unknown;
      colors?: unknown;
    };
    try {
      parsed = JSON.parse(rawText);
    } catch {
      res.status(502).json({ error: 'Gemini returned an unreadable palette response. Try again.' });
      return;
    }

    const colors = Array.isArray(parsed.colors) ? parsed.colors : [];
    const validColors = colors
      .filter((c): c is { name: string; hex: string; role: string } => {
        if (!c || typeof c !== 'object') return false;
        const entry = c as Record<string, unknown>;
        return typeof entry.hex === 'string' && HEX_COLOR_REGEX.test(entry.hex.trim());
      })
      .map((c) => ({
        name: typeof c.name === 'string' && c.name.trim() ? c.name.trim() : 'Color',
        hex: c.hex.trim().toUpperCase(),
        role: typeof c.role === 'string' && c.role.trim() ? c.role.trim() : 'Accent',
      }));

    if (validColors.length !== 5) {
      res.status(502).json({ error: 'Gemini returned an invalid five-color palette. Try again.' });
      return;
    }

    res.json({
      name: typeof parsed.name === 'string' && parsed.name.trim() ? parsed.name.trim() : `${style} Palette`,
      mood: typeof parsed.mood === 'string' && parsed.mood.trim() ? parsed.mood.trim() : style,
      tip:
        typeof parsed.tip === 'string' && parsed.tip.trim()
          ? parsed.tip.trim()
          : 'Lay down the lightest tones first, then build depth with midtones and finish with accents.',
      style,
      colors: validColors,
    });
  } catch (error) {
    const mapped = mapGeminiError(error);
    res.status(mapped.status).json({ error: mapped.message });
  }
});

async function startServer() {
  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true, hmr: false, ws: false },
      appType: 'spa',
    });
    app.get('/@vite/client', async (_req: Request, res: Response, next: NextFunction) => {
      try {
        const result = await vite.transformRequest('/@vite/client');
        if (!result) {
          next();
          return;
        }
        const patched = result.code.replace(
          'transport.connect(createHMRHandler(handleMessage));',
          '/* WebSocket HMR transport disabled */',
        );
        res.type('application/javascript').send(patched);
      } catch (err) {
        next(err);
      }
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.join(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('/{*path}', (_req: Request, res: Response) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`ColorNest listening on http://${HOST}:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start ColorNest server:', err);
  process.exit(1);
});
