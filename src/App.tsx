import { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowDownToLine,
  ArrowUpFromLine,
  Check,
  CheckCircle2,
  Clock3,
  ChevronDown,
  ChevronRight,
  Cloud,
  Copy,
  Download,
  FileImage,
  FilePlus2,
  Filter,
  Heart,
  ImagePlus,
  Layers3,
  Menu,
  Palette,
  Plus,
  Search,
  Share2,
  Settings2,
  Sparkles,
  Star,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import * as pdfjs from 'pdfjs-dist';
import type { PDFDocumentProxy } from 'pdfjs-dist';
import workerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import CloudHub from './cloud/CloudHub';
import { generatePalette, rememberTagCorrection, tagArtwork } from './cloud/gemini';
import {
  createArtworkPsd,
  createColoringPsd,
  createTransparentArtworkPng,
  createTransparentLineArtPng,
  ensureTransparentPng,
  extractTransparentPngFromPsd,
  hasOpaqueWhiteBackground,
} from './psdExport';
import { categoryTaxonomy } from './categoryTaxonomy';

pdfjs.GlobalWorkerOptions.workerSrc = workerUrl;

export type Art = {
  id: string;
  title: string;
  image: Blob;
  psd?: Blob;
  mime: string;
  sourceName: string;
  category: string;
  subcategory: string;
  topic: string;
  difficulty: string;
  theme: string;
  description: string;
  favorite: boolean;
  isCompleted?: boolean;
  copy: boolean;
  originalId?: string;
  shareCount?: number;
  lastSharedAt?: number;
  created: number;
  hash: string;
  palette?: PaletteData;
  aiSuggestedTags?: {
    title: string;
    category: string;
    subcategory: string;
    topic: string;
    difficulty: string;
    theme: string;
    description: string;
  };
};

export type PaletteData = {
  name: string;
  mood: string;
  tip: string;
  style?: string;
  colors: { name: string; hex: string; role: string }[];
};

const DB = 'colornest-web';
const STORE = 'artworks';

const taxonomy: Record<string, string[]> = Object.fromEntries(
  categoryTaxonomy.map((category) => [category.name, category.subcategories.map((subcategory) => subcategory.name)]),
) as Record<string, string[]>;

const topicTaxonomy: Record<string, Record<string, string[]>> = Object.fromEntries(
  categoryTaxonomy.map((category) => [
    category.name,
    Object.fromEntries(category.subcategories.map((subcategory) => [subcategory.name, subcategory.topics])),
  ]),
);

const filters = [
  'All',
  'User Gallery',
  'Originals',
  'Favorites',
  'In Progress',
  'Completed',
  'Easy',
  'Medium',
  'Intricate',
];

function BlobImage({ blob, alt }: { blob: Blob; alt: string }) {
  const [url, setUrl] = useState('');
  useEffect(() => {
    const objectUrl = URL.createObjectURL(blob);
    setUrl(objectUrl);
    return () => {
      URL.revokeObjectURL(objectUrl);
    };
  }, [blob]);
  if (!url) return null;
  return <img src={url} loading="lazy" alt={alt} />;
}

function openDb() {
  return new Promise<IDBDatabase>((resolve, reject) => {
    const r = indexedDB.open(DB, 1);
    r.onupgradeneeded = () => r.result.createObjectStore(STORE, { keyPath: 'id' });
    r.onsuccess = () => resolve(r.result);
    r.onerror = () => reject(r.error);
  });
}

async function writeStoredArt(a: Art) {
  const db = await openDb();
  const { psd: _psd, ...rest } = a;
  const stored: Art = { ...rest, mime: 'image/png' };
  return new Promise<void>((res, rej) => {
    const r = db.transaction(STORE, 'readwrite').objectStore(STORE).put(stored);
    r.onsuccess = () => res();
    r.onerror = () => rej(r.error);
  });
}

async function allArts(): Promise<Art[]> {
  const db = await openDb();
  const stored = await new Promise<Art[]>((res, rej) => {
    const r = db.transaction(STORE).objectStore(STORE).getAll();
    r.onsuccess = () => res(r.result as Art[]);
    r.onerror = () => rej(r.error);
  });
  const hydrated: Art[] = [];
  for (const item of stored) {
    if (item.image) {
      hydrated.push({ ...item, mime: item.mime || 'image/png' });
      continue;
    }
    if (item.psd) {
      const image = await extractTransparentPngFromPsd(item.psd);
      hydrated.push({ ...item, image, mime: 'image/png' });
    }
  }
  return hydrated;
}

async function putArt(a: Art) {
  const image = a.image.type === 'image/png' ? a.image : await imagePng(a.image);
  await writeStoredArt({ ...a, image, mime: 'image/png' });
}

async function removeArt(id: string) {
  const db = await openDb();
  return new Promise<void>((res, rej) => {
    const r = db.transaction(STORE, 'readwrite').objectStore(STORE).delete(id);
    r.onsuccess = () => res();
    r.onerror = () => rej(r.error);
  });
}

const uid = () => crypto.randomUUID();

async function visualFingerprint(blob: Blob): Promise<{ hash: bigint | null; aspect: number | null }> {
  let bitmap: ImageBitmap | undefined;
  try {
    bitmap = await createImageBitmap(blob);
    const aspect = bitmap.width / bitmap.height;
    if (!bitmap.width || !bitmap.height) return { hash: null, aspect: null };
    const canvas = document.createElement('canvas');
    canvas.width = 9;
    canvas.height = 8;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return { hash: null, aspect };
    ctx.drawImage(bitmap, 0, 0, 9, 8);
    const pixels = ctx.getImageData(0, 0, 9, 8).data;
    const luma: number[] = [];
    let min = 255;
    let max = 0;
    for (let i = 0; i < 72; i++) {
      const p = i * 4;
      const value = Math.floor((pixels[p] * 299 + pixels[p + 1] * 587 + pixels[p + 2] * 114) / 1000);
      luma.push(value);
      min = Math.min(min, value);
      max = Math.max(max, value);
    }
    if (max - min < 8) return { hash: null, aspect };
    let hash = 0n;
    let bit = 0n;
    for (let y = 0; y < 8; y++) {
      for (let x = 0; x < 8; x++) {
        if (luma[y * 9 + x] > luma[y * 9 + x + 1]) hash |= 1n << bit;
        bit++;
      }
    }
    return { hash, aspect };
  } catch {
    return { hash: null, aspect: null };
  } finally {
    bitmap?.close();
  }
}

function buildDuplicateGroups(
  items: Art[],
  fingerprints: Map<string, { hash: bigint | null; aspect: number | null }>,
): Art[][] {
  const result: Art[][] = [];
  for (const [, subset] of [
    ['originals', items.filter((a) => !a.copy)],
    ['copies', items.filter((a) => a.copy)],
  ] as const) {
    const used = new Set<string>();
    const exact = new Map<string, Art[]>();
    for (const art of subset) {
      const group = exact.get(art.hash) || [];
      group.push(art);
      exact.set(art.hash, group);
    }
    for (const group of exact.values()) {
      if (group.length > 1) {
        group.sort(
          (a, b) =>
            Number(b.favorite) - Number(a.favorite) ||
            Number(!!b.palette) - Number(!!a.palette) ||
            (b.shareCount || 0) - (a.shareCount || 0) ||
            a.created - b.created,
        );
        result.push(group);
        group.forEach((a) => used.add(a.id));
      }
    }
    const remaining = subset.filter(
      (a) => !used.has(a.id) && fingerprints.get(a.id)?.hash !== null && fingerprints.get(a.id)?.hash !== undefined,
    );
    const visited = new Set<string>();
    for (let i = 0; i < remaining.length; i++) {
      const anchor = remaining[i];
      if (visited.has(anchor.id)) continue;
      const fp = fingerprints.get(anchor.id)!;
      if (fp.hash === null) continue;
      const group = [anchor];
      for (let j = i + 1; j < remaining.length; j++) {
        const candidate = remaining[j];
        if (visited.has(candidate.id)) continue;
        const other = fingerprints.get(candidate.id)!;
        if (other.hash === null) continue;
        if (fp.aspect !== null && other.aspect !== null && Math.abs(fp.aspect - other.aspect) > 0.15) continue;
        let bits = fp.hash ^ other.hash;
        let distance = 0;
        while (bits) {
          distance += Number(bits & 1n);
          bits >>= 1n;
        }
        if (distance <= 2) group.push(candidate);
      }
      if (group.length > 1) {
        group.sort(
          (a, b) =>
            Number(b.favorite) - Number(a.favorite) ||
            Number(!!b.palette) - Number(!!a.palette) ||
            (b.shareCount || 0) - (a.shareCount || 0) ||
            a.created - b.created,
        );
        result.push(group);
        group.forEach((a) => visited.add(a.id));
      }
    }
  }
  return result;
}

async function hashBlob(b: Blob) {
  const bytes = await b.arrayBuffer();
  return [...new Uint8Array(await crypto.subtle.digest('SHA-256', bytes))]
    .map((x) => x.toString(16).padStart(2, '0'))
    .join('');
}

async function imagePng(blob: Blob): Promise<Blob> {
  if (blob.type === 'image/png') return blob;
  const bmp = await createImageBitmap(blob);
  const c = document.createElement('canvas');
  c.width = bmp.width;
  c.height = bmp.height;
  c.getContext('2d')!.drawImage(bmp, 0, 0);
  bmp.close();
  return await new Promise((res, rej) =>
    c.toBlob((x) => (x ? res(x) : rej(new Error('Image conversion failed'))), 'image/png'),
  );
}

async function makeArt(blob: Blob, name: string, category = 'Abstract, Artistic & Experimental'): Promise<Art> {
  const png = await imagePng(blob);
  const transparentPng = await ensureTransparentPng(png, category === 'User Gallery');
  return {
    id: uid(),
    title: name.replace(/\.[^.]+$/, '').replace(/[_-]+/g, ' ').trim() || 'Untitled Page',
    image: transparentPng,
    mime: 'image/png',
    sourceName: name,
    category,
    subcategory: '',
    topic: '',
    difficulty: 'Medium',
    theme: 'Creative',
    description: 'Imported coloring page.',
    favorite: false,
    isCompleted: false,
    copy: false,
    created: Date.now(),
    hash: await hashBlob(transparentPng),
  };
}

function paletteFor(a: Art): PaletteData {
  const sets = [
    ['#D98C70', '#E8B99A', '#F2D7B5', '#829B83', '#445E4C'],
    ['#B9A5CE', '#D8C8E7', '#E9D9CF', '#9BAFBD', '#596B7A'],
    ['#D8A64E', '#E8C982', '#F3E5BD', '#9BAE75', '#536A4E'],
  ];
  const idx = a.category.includes('Botanical') ? 0 : a.category.includes('Fantasy') ? 1 : 2;
  return {
    name: 'ColorNest suggested palette',
    mood: ['Garden calm', 'Dreamy twilight', 'Golden warmth'][idx],
    tip: 'Lay down the lightest tones first, then build depth with midtones and finish with small accents.',
    colors: sets[idx].map((hex, i) => ({
      name: ['Light', 'Soft', 'Midtone', 'Accent', 'Shadow'][i],
      hex,
      role: ['Base', 'Highlight', 'Main color', 'Accent', 'Shading'][i],
    })),
  };
}

function App() {
  const [arts, setArts] = useState<Art[]>([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState('All');
  const [category, setCategory] = useState('');
  const [subcategory, setSubcategory] = useState('');
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<Art | null>(null);
  const [importing, setImporting] = useState(false);
  const [progress, setProgress] = useState('');
  const [notice, setNotice] = useState('');
  const [sidebar, setSidebar] = useState(false);
  const [sort, setSort] = useState('Newest');
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [bulkMode, setBulkMode] = useState(false);
  const [showSettings, setShowSettings] = useState(false);
  const [duplicateGroups, setDuplicateGroups] = useState<Art[][]>([]);
  const [confirmState, setConfirmState] = useState<{ message: string; onConfirm: () => Promise<void> } | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const [dragging, setDragging] = useState(false);
  const dragDepth = useRef(0);

  const handleDragEnter = (e: React.DragEvent<HTMLElement>) => {
    e.preventDefault();
    dragDepth.current += 1;
    if (e.dataTransfer.types.includes('Files')) setDragging(true);
  };
  const handleDragLeave = (e: React.DragEvent<HTMLElement>) => {
    e.preventDefault();
    dragDepth.current = Math.max(0, dragDepth.current - 1);
    if (dragDepth.current === 0) setDragging(false);
  };
  const handleDrop = (e: React.DragEvent<HTMLElement>) => {
    e.preventDefault();
    dragDepth.current = 0;
    setDragging(false);
    const pdfs = Array.from(e.dataTransfer.files).filter(
      (file) => file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf'),
    );
    if (!pdfs.length) {
      setNotice('Drop one or more PDF files to import them.');
      return;
    }
    const transfer = new DataTransfer();
    pdfs.forEach((file) => transfer.items.add(file));
    void addFiles(transfer.files);
  };

  useEffect(() => {
    allArts()
      .then(setArts)
      .finally(() => setLoading(false));
  }, []);

  const refresh = async () => setArts(await allArts());

  useEffect(() => {
    let cancelled = false;
    const scan = async () => {
      const fingerprints = new Map<string, { hash: bigint | null; aspect: number | null }>();
      for (const art of arts) {
        if (cancelled) return;
        fingerprints.set(art.id, await visualFingerprint(art.image));
      }
      if (!cancelled) setDuplicateGroups(buildDuplicateGroups(arts, fingerprints));
    };
    void scan();
    return () => {
      cancelled = true;
    };
  }, [arts]);

  const visible = useMemo(
    () =>
      arts
        .filter((a) => {
          const f =
            filter === 'All' ||
            (filter === 'User Gallery' && (a.copy || a.category === 'User Gallery')) ||
            (filter === 'Originals' && !a.copy) ||
            (filter === 'Favorites' && a.favorite) ||
            (filter === 'In Progress' && !a.isCompleted) ||
            (filter === 'Completed' && !!a.isCompleted) ||
            a.difficulty === filter;
          const c = !category || a.category === category;
          const s = !subcategory || a.subcategory === subcategory;
          const q =
            !query ||
            [a.title, a.category, a.subcategory, a.topic, a.sourceName]
              .join(' ')
              .toLowerCase()
              .includes(query.toLowerCase());
          return f && c && s && q;
        })
        .sort((a, b) =>
          sort === 'A–Z'
            ? a.title.localeCompare(b.title)
            : sort === 'Z–A'
              ? b.title.localeCompare(a.title)
              : sort === 'Oldest'
                ? a.created - b.created
                : b.created - a.created,
        ),
    [arts, filter, category, subcategory, query, sort],
  );

  const counts = useMemo(
    () => ({
      all: arts.length,
      favorites: arts.filter((a) => a.favorite).length,
      copies: arts.filter((a) => a.copy).length,
      inProgress: arts.filter((a) => !a.isCompleted).length,
      completed: arts.filter((a) => !!a.isCompleted).length,
    }),
    [arts],
  );

  const addFiles = async (files: FileList | File[] | null) => {
    if (!files?.length) return;
    setImporting(true);
    let added = 0;
    try {
      const list = Array.from(files);
      for (let n = 0; n < list.length; n++) {
        const file = list[n];
        setProgress(`Processing ${n + 1} of ${list.length}: ${file.name}`);
        if (file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf')) {
          const data = await file.arrayBuffer();
          const pdf: PDFDocumentProxy = await pdfjs.getDocument({ data }).promise;
          for (let p = 1; p <= pdf.numPages; p++) {
            setProgress(`${file.name} · page ${p} of ${pdf.numPages}`);
            const page = await pdf.getPage(p);
            const viewport = page.getViewport({ scale: 1.8 });
            const canvas = document.createElement('canvas');
            canvas.width = Math.round(viewport.width);
            canvas.height = Math.round(viewport.height);
            await page.render({ canvasContext: canvas.getContext('2d')!, viewport }).promise;
            const blob = await new Promise<Blob>((res, rej) =>
              canvas.toBlob((b) => (b ? res(b) : rej(new Error('Could not render PDF page'))), 'image/png'),
            );
            const a = await makeArt(blob, `${file.name.replace(/\.pdf$/i, '')} - Page ${p}`);
            await putArt(a);
            added++;
            page.cleanup();
          }
          pdf.destroy();
        } else if (file.type.startsWith('image/')) {
          const a = await makeArt(file, file.name);
          await putArt(a);
          added++;
        }
      }
      await refresh();
      setNotice(`Imported ${added} page${added === 1 ? '' : 's'} successfully.`);
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Import failed.');
    } finally {
      setImporting(false);
      setProgress('');
      if (fileRef.current) fileRef.current.value = '';
    }
  };

  const update = async (a: Art) => {
    const previous = arts.find((item) => item.id === a.id);
    await putArt(a);
    await refresh();
    setSelected(null);
    if (previous?.aiSuggestedTags) {
      await rememberTagCorrection(previous.aiSuggestedTags, a);
    }
  };

  const toggleBulk = (id: string) =>
    setSelectedIds((v) => (v.includes(id) ? v.filter((x) => x !== id) : [...v, id]));

  const createBackup = async () => {
    const payload = await Promise.all(
      arts.map(async (a) => {
        const { image, psd: _psd, ...meta } = a;
        const transparentPng = await ensureTransparentPng(image, a.copy);
        return { ...meta, mime: 'image/png', imageData: await blobToData(transparentPng) };
      }),
    );
    return new Blob(
      [
        JSON.stringify({
          version: 4,
          storageFormat: 'transparent-png',
          exportedAt: new Date().toISOString(),
          artworks: payload,
        }),
      ],
      { type: 'application/json' },
    );
  };

  const exportBackup = async () => download(await createBackup(), 'colornest-backup.json');

  const shareBackup = async () => {
    try {
      await shareBlob(await createBackup(), 'colornest-backup.json', 'ColorNest library backup');
      setNotice('Backup ready to share.');
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not share the backup.');
    }
  };

  const shareArt = async (a: Art) => {
    try {
      const transparentPng = await ensureTransparentPng(a.image, a.copy);
      await shareBlob(transparentPng, `${a.title.replace(/[\\/:*?"<>|]/g, '_')}.png`, a.title);
      setNotice('Page ready to share.');
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not share this page.');
    }
  };

  const shareCopy = async (a: Art) => {
    const now = Date.now();
    const copy: Art = a.copy
      ? { ...a, shareCount: (a.shareCount || 0) + 1, lastSharedAt: now }
      : {
          ...a,
          id: uid(),
          title: a.title + ' — Copy',
          isCompleted: false,
          copy: true,
          category: 'User Gallery',
          originalId: a.id,
          created: now,
          favorite: false,
          shareCount: 1,
          lastSharedAt: now,
        };
    try {
      await putArt(copy);
      await refresh();
      const layered = await createArtworkPsd(copy.image);
      await shareBlob(
        layered,
        `${copy.title.replace(/[\\/:*?"<>|]/g, '_')}.psd`,
        `${copy.title} — layered coloring PSD`,
      );
      setNotice(a.copy ? 'User Gallery copy shared.' : 'Created a tracked User Gallery copy and opened sharing.');
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'The copy was saved, but sharing failed.');
    }
  };

  const shareArtPsd = async (a: Art) => {
    try {
      setNotice('Preparing layered PSD…');
      const psd = await (a.copy ? createArtworkPsd(a.image) : createColoringPsd(a.image));
      await shareBlob(psd, `${a.title.replace(/[\\/:*?"<>|]/g, '_')}.psd`, `${a.title} — layered coloring PSD`);
      setNotice('Layered PSD ready to share.');
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not create or share the PSD.');
    }
  };

  const processAllAsTransparentPng = async (targetIds?: string[]) => {
    const targets = targetIds ? arts.filter((a) => targetIds.includes(a.id)) : arts;
    if (!targets.length) return;
    setImporting(true);
    let converted = 0;
    let alreadyTransparent = 0;
    let failed = 0;
    try {
      for (let i = 0; i < targets.length; i++) {
        const item = targets[i];
        setProgress(`Processing ${i + 1} of ${targets.length}: ${item.title}`);
        try {
          const needsStrip = await hasOpaqueWhiteBackground(item.image);
          if (!needsStrip && item.image.type === 'image/png' && item.mime === 'image/png' && !item.psd) {
            alreadyTransparent++;
            continue;
          }
          const transparentPng = await (item.copy
            ? createTransparentArtworkPng(item.image)
            : createTransparentLineArtPng(item.image));
          const hash = await hashBlob(transparentPng);
          await putArt({ ...item, image: transparentPng, psd: undefined, mime: 'image/png', hash });
          converted++;
        } catch {
          failed++;
        }
      }
      await refresh();
      const summary = [`${converted} converted`];
      if (alreadyTransparent) summary.push(`${alreadyTransparent} already transparent`);
      if (failed) summary.push(`${failed} failed`);
      setNotice(`Transparent PNG processing finished: ${summary.join(', ')}.`);
    } finally {
      setImporting(false);
      setProgress('');
    }
  };

  const importBackup = async (file: File) => {
    try {
      const data = JSON.parse(await file.text());
      for (const x of data.artworks ?? []) {
        const { imageData, psdData, ...a } = x;
        let image: Blob | null = null;
        if (imageData) {
          image = await ensureTransparentPng(await dataToBlob(imageData), Boolean(a.copy));
        } else if (psdData) {
          image = await extractTransparentPngFromPsd(await dataToBlob(psdData));
        }
        if (!image) continue;
        await putArt({ ...a, image, psd: undefined, mime: 'image/png', hash: a.hash || (await hashBlob(image)) });
      }
      await refresh();
      setNotice('Backup restored as transparent PNGs.');
    } catch {
      setNotice('That backup file could not be read.');
    }
  };

  const title = category ? category : filter === 'All' ? 'Your collection' : filter;

  return (
    <div className="app-shell">
      <aside className={`sidebar ${sidebar ? 'open' : ''}`}>
        <div className="brand">
          <div className="brand-mark">
            <Layers3 size={21} />
          </div>
          <div>
            <strong>ColorNest</strong>
            <small>your coloring library</small>
          </div>
          <button className="icon-btn mobile-close" onClick={() => setSidebar(false)}>
            <X />
          </button>
        </div>
        <div className="side-label">LIBRARY</div>
        {filters.map((f, i) => (
          <button
            key={f}
            className={`nav-item ${filter === f && !category ? 'active' : ''}`}
            onClick={() => {
              setFilter(f);
              setCategory('');
              setSubcategory('');
              setSidebar(false);
            }}
          >
            <span>
              {
                [
                  <Layers3 key="all" />,
                  <ImagePlus key="ug" />,
                  <FileImage key="orig" />,
                  <Heart key="fav" />,
                  <Clock3 key="ip" />,
                  <CheckCircle2 key="done" />,
                  <Star key="easy" />,
                  <Star key="med" />,
                  <Star key="int" />,
                ][i]
              }
            </span>
            {f}
            <em>
              {f === 'All'
                ? counts.all
                : f === 'Favorites'
                  ? counts.favorites
                  : f === 'User Gallery'
                    ? counts.copies
                    : f === 'In Progress'
                      ? counts.inProgress
                      : f === 'Completed'
                        ? counts.completed
                        : ''}
            </em>
          </button>
        ))}
        <div className="side-label category-label">
          CATEGORIES{' '}
          <button
            onClick={() => {
              setCategory('');
              setSubcategory('');
            }}
          >
            Clear
          </button>
        </div>
        <div className="category-list">
          {Object.entries(taxonomy).map(([cat, subs]) => (
            <div key={cat}>
              <button
                className={`category-link ${category === cat ? 'chosen' : ''}`}
                onClick={() => {
                  setCategory(category === cat ? '' : cat);
                  setSubcategory('');
                  setFilter('All');
                  setSidebar(false);
                }}
              >
                {cat}
                <ChevronRight size={14} />
              </button>
              {category === cat && (
                <div className="sub-list">
                  {subs.map((s) => (
                    <button
                      key={s}
                      className={subcategory === s ? 'chosen' : ''}
                      onClick={() => {
                        setSubcategory(subcategory === s ? '' : s);
                        setFilter('All');
                        setSidebar(false);
                      }}
                    >
                      {s}
                    </button>
                  ))}
                </div>
              )}
            </div>
          ))}
        </div>
        <div className="sidebar-bottom">
          <div className="storage-note">
            <Cloud size={16} />
            <span>
              <b>Stored on this device</b>
              <small>Your library is saved in this browser.</small>
            </span>
          </div>
          <button className="nav-item" onClick={() => setShowSettings(true)}>
            <Settings2 size={17} /> Settings &amp; backup
          </button>
        </div>
      </aside>
      {sidebar && <div className="scrim" onClick={() => setSidebar(false)} />}
      <main
        className="main"
        onDragEnter={handleDragEnter}
        onDragOver={(e) => e.preventDefault()}
        onDragLeave={handleDragLeave}
        onDrop={handleDrop}
      >
        {dragging && (
          <div className="pdf-drop-overlay">
            <div className="pdf-drop-card">
              <FilePlus2 size={38} />
              <strong>Drop PDF files to import</strong>
              <span>Each PDF page will be added to your ColorNest library.</span>
            </div>
          </div>
        )}
        <header className="topbar">
          <button className="icon-btn menu-btn" onClick={() => setSidebar(true)}>
            <Menu />
          </button>
          <div className="breadcrumb">
            ColorNest <ChevronRight size={14} />
            <b>{title}</b>
          </div>
          <div className="top-actions">
            <button className="button secondary" onClick={() => setShowSettings(true)}>
              <Cloud size={16} /> Backup
            </button>
            <button className="button primary" onClick={() => fileRef.current?.click()}>
              <Plus size={17} /> Import pages
            </button>
            <input
              ref={fileRef}
              hidden
              type="file"
              multiple
              accept="image/*,application/pdf,.pdf"
              onChange={(e) => addFiles(e.target.files)}
            />
          </div>
        </header>
        <div className="content">
          <section className="welcome">
            <div>
              <div className="eyebrow">A LITTLE SPACE FOR CREATIVITY</div>
              <h1>{title === 'Your collection' ? 'A home for every page.' : title}</h1>
              <p>
                Keep your coloring pages organized, find the perfect page, and gather inspiration for your next quiet
                moment.
              </p>
            </div>
            <div className="welcome-art">
              <div className="sun" />
              <div className="leaf leaf-one" />
              <div className="leaf leaf-two" />
              <div className="flower">✿</div>
            </div>
          </section>
          <div className="stats">
            <div>
              <span>COLLECTION</span>
              <b>{counts.all}</b>
              <small>pages saved</small>
            </div>
            <div>
              <span>FAVORITES</span>
              <b>{counts.favorites}</b>
              <small>loved pages</small>
            </div>
            <div>
              <span>USER GALLERY</span>
              <b>{counts.copies}</b>
              <small>colored copies</small>
            </div>
          </div>
          <div className="toolbar">
            <div className="searchbox">
              <Search size={18} />
              <input
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search titles, topics, categories…"
              />
              {query && (
                <button onClick={() => setQuery('')}>
                  <X size={15} />
                </button>
              )}
            </div>
            <div className="toolbar-right">
              <label className="sort-select">
                <Filter size={15} />
                <select value={sort} onChange={(e) => setSort(e.target.value)}>
                  <option>Newest</option>
                  <option>Oldest</option>
                  <option>A–Z</option>
                  <option>Z–A</option>
                </select>
                <ChevronDown size={14} />
              </label>
              <button
                className={bulkMode ? 'button selected' : 'button secondary'}
                onClick={() => {
                  setBulkMode(!bulkMode);
                  setSelectedIds([]);
                }}
              >
                <Check size={15} /> Select
              </button>
            </div>
          </div>
          {bulkMode && (
            <div className="bulkbar">
              <span>{selectedIds.length} selected</span>
              <button onClick={() => setSelectedIds(visible.map((a) => a.id))}>Select visible</button>
              <button
                disabled={!selectedIds.length}
                onClick={async () => {
                  for (const id of selectedIds) {
                    const a = arts.find((x) => x.id === id);
                    if (a) await putArt({ ...a, favorite: true });
                  }
                  await refresh();
                  setSelectedIds([]);
                  setBulkMode(false);
                }}
              >
                Add favorites
              </button>
              <button
                disabled={!selectedIds.length || importing}
                onClick={async () => {
                  const ids = [...selectedIds];
                  setSelectedIds([]);
                  setBulkMode(false);
                  await processAllAsTransparentPng(ids);
                }}
              >
                Make transparent PNG
              </button>
              <button
                className="danger-text"
                disabled={!selectedIds.length}
                onClick={() => {
                  setConfirmState({
                    message: `Delete ${selectedIds.length} selected page${selectedIds.length === 1 ? '' : 's'}?`,
                    onConfirm: async () => {
                      for (const id of selectedIds) await removeArt(id);
                      await refresh();
                      setSelectedIds([]);
                      setBulkMode(false);
                    },
                  });
                }}
              >
                Delete
              </button>
            </div>
          )}
          {loading ? (
            <div className="empty">
              <div className="spinner" />
              <p>Opening your library…</p>
            </div>
          ) : visible.length === 0 ? (
            <div className="empty">
              <div className="empty-icon">
                <FileImage size={30} />
              </div>
              <h2>{arts.length ? 'No pages found' : 'Your collection starts here'}</h2>
              <p>
                {arts.length
                  ? 'Try a different search or category.'
                  : 'Import PDFs or images to start building your personal coloring library.'}
              </p>
              <button className="button primary" onClick={() => fileRef.current?.click()}>
                <Plus size={16} /> Import your first pages
              </button>
            </div>
          ) : (
            <div className="art-grid">
              {visible.map((a) => (
                <article className={`art-card ${selectedIds.includes(a.id) ? 'marked' : ''}`} key={a.id}>
                  <div className="art-image" onClick={() => (bulkMode ? toggleBulk(a.id) : setSelected(a))}>
                    {bulkMode && (
                      <span className="select-dot">{selectedIds.includes(a.id) && <Check size={14} />}</span>
                    )}
                    <BlobImage blob={a.image} alt={a.title} />
                  </div>
                  <div className="art-info">
                    <div className="art-caption">
                      {a.copy && <span className="copy-tag">USER GALLERY</span>}
                      <span className="view-details" onClick={() => setSelected(a)}>
                        View details <ChevronRight size={13} />
                      </span>
                    </div>
                    <div className="art-title-row">
                      <h3 onClick={() => setSelected(a)}>{a.title}</h3>
                      <button
                        className={a.favorite ? 'heart-btn liked' : 'heart-btn'}
                        onClick={async () => {
                          await putArt({ ...a, favorite: !a.favorite });
                          await refresh();
                        }}
                      >
                        <Heart size={17} fill={a.favorite ? 'currentColor' : 'none'} />
                      </button>
                    </div>
                    <p>{a.topic || a.subcategory || a.category}</p>
                    <div className="art-meta">
                      <span>{a.difficulty}</span>
                      <span>·</span>
                      <span>{new Date(a.created).toLocaleDateString()}</span>
                    </div>
                  </div>
                </article>
              ))}
            </div>
          )}
          <footer className="footer">
            <span>COLORNEST · A PERSONAL COLORING PAGE LIBRARY</span>
            <span>
              {visible.length} of {arts.length} pages
            </span>
          </footer>
        </div>
      </main>
      {importing && (
        <div className="toast progress-toast">
          <div className="spinner small" />
          <span>{progress || 'Importing…'}</span>
        </div>
      )}
      {notice && (
        <div className="toast" onClick={() => setNotice('')}>
          {notice}
          <button>
            <X size={15} />
          </button>
        </div>
      )}
      {confirmState && (
        <div
          className="modal-backdrop"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) setConfirmState(null);
          }}
        >
          <div className="settings-modal" style={{ width: 'min(420px, 100%)' }}>
            <div className="modal-head">
              <div>
                <span className="eyebrow">CONFIRM</span>
                <h2>Are you sure?</h2>
              </div>
              <button className="icon-btn" onClick={() => setConfirmState(null)}>
                <X />
              </button>
            </div>
            <p style={{ fontSize: 13, color: '#61574c', lineHeight: 1.6, margin: '0 0 18px' }}>
              {confirmState.message}
            </p>
            <div className="detail-actions">
              <button className="button secondary" onClick={() => setConfirmState(null)}>
                Cancel
              </button>
              <button
                className="button primary"
                onClick={async () => {
                  const action = confirmState.onConfirm;
                  setConfirmState(null);
                  await action();
                }}
              >
                Delete
              </button>
            </div>
          </div>
        </div>
      )}
      {selected && (
        <Detail
          art={selected}
          onClose={() => setSelected(null)}
          onShare={() => shareArt(selected)}
          onShareCopy={() => shareCopy(selected)}
          onSharePsd={() => shareArtPsd(selected)}
          onUpdate={update}
          onNotice={setNotice}
          onDelete={() => {
            setConfirmState({
              message: 'Delete this page from your library?',
              onConfirm: async () => {
                await removeArt(selected.id);
                await refresh();
                setSelected(null);
              },
            });
          }}
          onCopy={async () => {
            const copy = {
              ...selected,
              id: uid(),
              title: selected.title + ' — Copy',
              isCompleted: false,
              copy: true,
              category: 'User Gallery',
              originalId: selected.id,
              created: Date.now(),
              favorite: false,
            };
            await putArt(copy);
            await refresh();
            setNotice('Added a copy to User Gallery.');
          }}
        />
      )}
      {showSettings && (
        <SettingsModal
          onClose={() => setShowSettings(false)}
          onExport={exportBackup}
          onShareExport={shareBackup}
          onImport={importBackup}
          duplicates={duplicateGroups}
          onResolve={async (g) => {
            for (const a of g.slice(1)) await removeArt(a.id);
            await refresh();
          }}
          arts={arts}
          importing={importing}
          onProcessAllTransparent={() => processAllAsTransparentPng()}
          onImportArts={async (items) => {
            for (const item of items) {
              const image = await ensureTransparentPng(item.image, item.copy);
              await putArt({ ...item, image, psd: undefined, mime: 'image/png', hash: item.hash || (await hashBlob(image)) });
            }
            await refresh();
          }}
          onImportFiles={async (files) => {
            await addFiles(files);
          }}
          onRefresh={refresh}
          onNotice={setNotice}
        />
      )}
    </div>
  );
}

function Detail({
  art,
  onClose,
  onShare,
  onShareCopy,
  onSharePsd,
  onUpdate,
  onDelete,
  onCopy,
  onNotice,
}: {
  art: Art;
  onClose: () => void;
  onShare: () => void;
  onShareCopy: () => void;
  onSharePsd: () => void;
  onUpdate: (a: Art) => Promise<void>;
  onDelete: () => void;
  onCopy: () => void;
  onNotice: (s: string) => void;
}) {
  const [draft, setDraft] = useState(art);
  const [aiBusy, setAiBusy] = useState<'tag' | 'palette' | null>(null);
  const copyImageRef = useRef<HTMLInputElement>(null);

  useEffect(() => setDraft(art), [art]);
  const cats = Object.keys(taxonomy);
  const topicOptions = topicTaxonomy[draft.category]?.[draft.subcategory] || [];

  const handleAiTag = async () => {
    setAiBusy('tag');
    try {
      const tags = await tagArtwork(draft);
      setDraft({ ...draft, ...tags, aiSuggestedTags: tags });
      onNotice('Gemini suggested tags applied. Save changes to keep them.');
    } catch (error) {
      onNotice(error instanceof Error ? error.message : 'Could not analyze artwork with Gemini.');
    } finally {
      setAiBusy(null);
    }
  };

  const handleAiPalette = async () => {
    setAiBusy('palette');
    try {
      const palette = await generatePalette(draft);
      setDraft({ ...draft, palette });
      onNotice('Gemini color palette generated.');
    } catch (error) {
      onNotice(error instanceof Error ? error.message : 'Could not generate palette with Gemini.');
      setDraft({ ...draft, palette: paletteFor(draft) });
    } finally {
      setAiBusy(null);
    }
  };

  return (
    <div
      className="modal-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="detail-modal">
        <div className="modal-head">
          <div>
            <span className="eyebrow">PAGE DETAILS</span>
            <h2>{art.title}</h2>
          </div>
          <button className="icon-btn" onClick={onClose}>
            <X />
          </button>
        </div>
        <div className="detail-layout">
          <div className="detail-preview">
            <BlobImage blob={art.image} alt={art.title} />
          </div>
          <div className="detail-fields">
            <label>
              Title
              <input value={draft.title} onChange={(e) => setDraft({ ...draft, title: e.target.value })} />
            </label>
            <label>
              Category
              <select
                value={draft.category}
                onChange={(e) => setDraft({ ...draft, category: e.target.value, subcategory: '', topic: '' })}
              >
                {cats.map((c) => (
                  <option key={c}>{c}</option>
                ))}
              </select>
            </label>
            <label>
              Subcategory
              <select
                value={draft.subcategory}
                onChange={(e) => setDraft({ ...draft, subcategory: e.target.value })}
              >
                <option value="">Choose subcategory</option>
                {(taxonomy[draft.category] || []).map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </select>
            </label>
            <label>
              Topic
              <input
                list="colornest-topic-options"
                value={draft.topic}
                onChange={(e) => setDraft({ ...draft, topic: e.target.value })}
                placeholder="Choose or type a topic"
              />
              <datalist id="colornest-topic-options">
                {topicOptions.map((topic) => (
                  <option key={topic} value={topic} />
                ))}
              </datalist>
            </label>
            <label>
              Difficulty
              <select
                value={draft.difficulty}
                onChange={(e) => setDraft({ ...draft, difficulty: e.target.value })}
              >
                <option>Easy</option>
                <option>Medium</option>
                <option>Intricate</option>
              </select>
            </label>
            <label>
              Illustration Notes
              <textarea
                rows={3}
                value={draft.description}
                onChange={(e) => setDraft({ ...draft, description: e.target.value })}
              />
            </label>
            <div className="palette-panel">
              <div className="palette-title">
                <Palette size={16} /> Color inspiration
                <button disabled={aiBusy !== null} onClick={handleAiTag}>
                  <Sparkles size={14} /> {aiBusy === 'tag' ? 'Tagging…' : 'Auto-tag'}
                </button>
                <button style={{ marginLeft: 8 }} disabled={aiBusy !== null} onClick={handleAiPalette}>
                  <Sparkles size={14} /> {aiBusy === 'palette' ? 'Generating…' : 'Suggest palette'}
                </button>
              </div>
              {draft.palette ? (
                <>
                  <b>{draft.palette.name}</b>
                  <div className="swatches">
                    {draft.palette.colors.map((c) => (
                      <div title={`${c.name} · ${c.hex} (${c.role})`} style={{ background: c.hex }} key={c.hex} />
                    ))}
                  </div>
                  <small>{draft.palette.tip}</small>
                </>
              ) : (
                <small>Generate a simple color direction for this page.</small>
              )}
            </div>
            <div className="detail-actions">
              {art.copy && (
                <>
                  <input
                    ref={copyImageRef}
                    hidden
                    type="file"
                    accept="image/*"
                    onChange={async (e) => {
                      const input = e.currentTarget;
                      const file = input.files?.[0];
                      if (!file) return;
                      try {
                        const image = await ensureTransparentPng(file, true);
                        await onUpdate({
                          ...draft,
                          image,
                          psd: undefined,
                          mime: 'image/png',
                          sourceName: file.name,
                          hash: await hashBlob(image),
                        });
                      } catch (err) {
                        onNotice(err instanceof Error ? err.message : 'Could not update this copy.');
                      } finally {
                        input.value = '';
                      }
                    }}
                  />
                  <button className="button secondary" onClick={() => copyImageRef.current?.click()}>
                    <Upload size={15} /> Update Copy from Exported Image
                  </button>
                </>
              )}
              <button
                className={draft.isCompleted ? 'button selected' : 'button secondary'}
                onClick={() => setDraft({ ...draft, isCompleted: !draft.isCompleted })}
              >
                <CheckCircle2 size={15} />
                {draft.isCompleted ? 'Mark in progress' : 'Mark completed'}
              </button>
              <button className="button secondary" onClick={onCopy}>
                <Copy size={15} /> Add to User Gallery
              </button>
              <button className="button primary" onClick={() => onUpdate(draft)}>
                <Check size={15} /> Save changes
              </button>
            </div>
            {(art.shareCount || 0) > 0 && (
              <small className="cloud-status">
                Shared {art.shareCount} time{art.shareCount === 1 ? '' : 's'}
                {art.lastSharedAt ? ` · Last shared ${new Date(art.lastSharedAt).toLocaleString()}` : ''}
              </small>
            )}
            <div className="detail-bottom">
              <button onClick={onShareCopy}>
                <Share2 size={14} /> Share Copy (PSD)
              </button>
              <button onClick={onSharePsd}>
                <Layers3 size={14} /> Share layered PSD
              </button>
              <button
                onClick={() =>
                  void (async () => {
                    try {
                      const psd = await (art.copy ? createArtworkPsd(art.image) : createColoringPsd(art.image));
                      download(psd, art.title + '.psd');
                    } catch (error) {
                      onNotice(error instanceof Error ? error.message : 'Could not prepare layered PSD.');
                    }
                  })()
                }
              >
                <Download size={14} /> Download layered PSD
              </button>
              <button onClick={onShare}>
                <Share2 size={14} /> Share PNG
              </button>
              <button
                onClick={() =>
                  void ensureTransparentPng(art.image, art.copy)
                    .then((png) => download(png, art.title + '.png'))
                    .catch((error) =>
                      onNotice(error instanceof Error ? error.message : 'Could not prepare transparent PNG.'),
                    )
                }
              >
                <Download size={14} /> Download PNG
              </button>
              <button className="danger-text" onClick={onDelete}>
                <Trash2 size={14} /> Delete page
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function SettingsModal({
  onClose,
  onExport,
  onShareExport,
  onImport,
  duplicates,
  onResolve,
  arts,
  importing,
  onProcessAllTransparent,
  onImportArts,
  onImportFiles,
  onRefresh,
  onNotice,
}: {
  onClose: () => void;
  onExport: () => void;
  onShareExport: () => void;
  onImport: (f: File) => void;
  duplicates: Art[][];
  onResolve: (g: Art[]) => void;
  arts: Art[];
  importing: boolean;
  onProcessAllTransparent: () => Promise<void>;
  onImportArts: (items: Art[]) => Promise<void>;
  onImportFiles: (files: File[]) => Promise<void>;
  onRefresh: () => Promise<void>;
  onNotice: (s: string) => void;
}) {
  const ref = useRef<HTMLInputElement>(null);
  return (
    <div
      className="modal-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="settings-modal">
        <div className="modal-head">
          <div>
            <span className="eyebrow">YOUR COLORNEST</span>
            <h2>Settings &amp; backup</h2>
          </div>
          <button className="icon-btn" onClick={onClose}>
            <X />
          </button>
        </div>
        <section className="settings-section">
          <h3>
            <FileImage size={17} /> Transparent PNG format <span className="count-pill">{arts.length}</span>
          </h3>
          <p>
            All newly imported pages are saved as transparent PNGs with white paper backgrounds removed. Run this tool
            to convert every existing page in your library into transparent PNG format.
          </p>
          <button
            className="button primary"
            disabled={!arts.length || importing}
            onClick={() => void onProcessAllTransparent()}
          >
            <Sparkles size={16} /> Process all as transparent PNG
          </button>
        </section>
        <section className="settings-section">
          <h3>
            <ArrowUpFromLine size={17} /> Export your library
          </h3>
          <p>Download a backup containing your artwork and organization details. Keep it somewhere safe.</p>
          <div className="detail-actions">
            <button className="button primary" onClick={onExport}>
              <Download size={16} /> Download backup
            </button>
            <button className="button secondary" onClick={onShareExport}>
              <Share2 size={16} /> Share backup
            </button>
          </div>
        </section>
        <section className="settings-section">
          <h3>
            <ArrowDownToLine size={17} /> Restore a backup
          </h3>
          <p>Restore a previously exported ColorNest JSON backup into this browser.</p>
          <input
            ref={ref}
            hidden
            type="file"
            accept=".json,application/json"
            onChange={(e) => e.target.files?.[0] && onImport(e.target.files[0])}
          />
          <button className="button secondary" onClick={() => ref.current?.click()}>
            <Upload size={16} /> Choose backup file
          </button>
        </section>
        <section className="settings-section">
          <h3>
            <Copy size={17} /> Duplicate pages <span className="count-pill">{duplicates.length}</span>
          </h3>
          <p>
            Finds exact file matches and visually similar artwork using perceptual image fingerprints. Originals and
            intentional User Gallery copies are scanned separately.
          </p>
          {duplicates.length ? (
            duplicates.map((g) => (
              <div className="duplicate-row" key={`${g[0].copy ? 'copy' : 'original'}-${g[0].hash}-${g.length}`}>
                <span>
                  {g.length} similar pages: “{g[0].title}”
                  {g.some((a) => a.hash !== g[0].hash) ? ' · visual match' : ' · exact match'}
                </span>
                <button onClick={() => onResolve(g)}>Keep first, remove rest</button>
              </div>
            ))
          ) : (
            <small>No exact or visually similar duplicates found.</small>
          )}
        </section>
        <CloudHub
          arts={arts}
          onImport={onImportArts}
          onImportFiles={onImportFiles}
          onRefresh={onRefresh}
          onNotice={onNotice}
        />
      </div>
    </div>
  );
}

async function shareBlob(blob: Blob, name: string, title: string) {
  const file = new File([blob], name, { type: blob.type || 'application/octet-stream' });
  if (navigator.share && (!navigator.canShare || navigator.canShare({ files: [file] }))) {
    await navigator.share({ title, files: [file] });
    return;
  }
  throw new Error(
    'Sharing files is not supported in this browser. Use Download instead, or open ColorNest in a browser that supports file sharing.',
  );
}

function download(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  a.click();
  URL.revokeObjectURL(url);
}

function blobToData(blob: Blob) {
  return new Promise<string>((res, rej) => {
    const r = new FileReader();
    r.onload = () => res(String(r.result));
    r.onerror = () => rej(r.error);
    r.readAsDataURL(blob);
  });
}

async function dataToBlob(url: string) {
  const r = await fetch(url);
  return await r.blob();
}

export default App;
