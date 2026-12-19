import { useState } from 'react';
import {
  ArrowDownToLine,
  ArrowLeftRight,
  Cloud,
  ExternalLink,
  HardDrive,
  KeyRound,
  ShieldCheck,
  Sparkles,
  Trash2,
  UserPlus,
} from 'lucide-react';
import type { Art } from '../App';
import {
  authorizeDrive,
  getOrCreateDriveFolder,
  createDriveShortcut,
  listColorNestFiles,
  listDriveFolder,
  uploadBlob,
  downloadDriveFile,
  deleteDriveFile,
  type GoogleAccount,
} from './googleDrive';
import { generatePalette, tagArtwork } from './gemini';
import {
  createArtworkPsd,
  createColoringPsd,
  ensureTransparentPng,
  extractTransparentPngFromPsd,
} from '../psdExport';

type DriveBrowseItem = { id: string; name: string; mimeType: string; size?: string; modifiedTime?: string };
type Props = {
  arts: Art[];
  onImport: (arts: Art[]) => Promise<void>;
  onImportFiles: (files: File[]) => Promise<void>;
  onRefresh: () => Promise<void>;
  onNotice: (s: string) => void;
};
type SavedAccount = GoogleAccount;
const ACCOUNTS_KEY = 'colornest.drive.accounts.v1';
const PRIMARY_KEY = 'colornest.drive.primary.v1';

function readAccounts(): SavedAccount[] {
  try {
    return JSON.parse(localStorage.getItem(ACCOUNTS_KEY) || '[]');
  } catch {
    return [];
  }
}

export default function CloudHub({ arts, onImport, onImportFiles, onRefresh, onNotice }: Props) {
  const [accounts, setAccounts] = useState<SavedAccount[]>(readAccounts);
  const [primary, setPrimary] = useState(localStorage.getItem(PRIMARY_KEY) || '');
  const [busy, setBusy] = useState('');
  const [progress, setProgress] = useState('');
  const [aiArt, setAiArt] = useState<Art | null>(null);
  const [selectedAiIds, setSelectedAiIds] = useState<string[]>([]);
  const [paletteStyle, setPaletteStyle] = useState('Auto Match');
  const [transferOpen, setTransferOpen] = useState(false);
  const [transferSource, setTransferSource] = useState('');
  const [transferTarget, setTransferTarget] = useState('');
  const [driveOpen, setDriveOpen] = useState(false);
  const [driveFolder, setDriveFolder] = useState('root');
  const [driveTrail, setDriveTrail] = useState([{ id: 'root', name: 'My Drive' }]);
  const [driveItems, setDriveItems] = useState<DriveBrowseItem[]>([]);
  const [driveQuery, setDriveQuery] = useState('');
  const [driveSelected, setDriveSelected] = useState<string[]>([]);
  const [driveLoading, setDriveLoading] = useState(false);

  const saveAccounts = (next: SavedAccount[], main = primary) => {
    setAccounts(next);
    localStorage.setItem(ACCOUNTS_KEY, JSON.stringify(next));
    setPrimary(main);
    if (main) localStorage.setItem(PRIMARY_KEY, main);
    else localStorage.removeItem(PRIMARY_KEY);
  };

  const withDrive = async (email: string) => {
    const result = await authorizeDrive(false, email);
    return result.token;
  };

  const addAccount = async () => {
    setBusy('Connecting Google Drive');
    try {
      const { account } = await authorizeDrive(true);
      const next = [...accounts.filter((a) => a.email !== account.email), account];
      saveAccounts(next, primary || account.email);
      onNotice(`Connected ${account.email} to Drive.`);
    } catch (e) {
      onNotice(e instanceof Error ? e.message : 'Google account connection failed.');
    } finally {
      setBusy('');
    }
  };

  const removeAccount = (email: string) => {
    const next = accounts.filter((a) => a.email !== email);
    saveAccounts(next, primary === email ? next[0]?.email || '' : primary);
  };

  const openDriveImport = async () => {
    if (!primary) throw new Error('Connect a Google Drive account and choose it as primary first.');
    setDriveLoading(true);
    try {
      const token = await withDrive(primary);
      const items = await listDriveFolder(token, 'root', '');
      setDriveFolder('root');
      setDriveTrail([{ id: 'root', name: 'My Drive' }]);
      setDriveItems(items);
      setDriveSelected([]);
      setDriveQuery('');
      setDriveOpen(true);
    } finally {
      setDriveLoading(false);
    }
  };

  const loadDriveFolder = async (folderId: string, query = driveQuery) => {
    if (!primary) throw new Error('Choose a primary Google Drive account first.');
    setDriveLoading(true);
    try {
      const token = await withDrive(primary);
      setDriveItems(await listDriveFolder(token, folderId, query));
      setDriveFolder(folderId);
    } finally {
      setDriveLoading(false);
    }
  };

  const importDriveSelection = async () => {
    const chosen = driveItems.filter(
      (f) => driveSelected.includes(f.id) && (f.mimeType === 'application/pdf' || f.mimeType.startsWith('image/')),
    );
    if (!chosen.length) throw new Error('Select at least one PDF or image file.');
    const token = await withDrive(primary);
    const files: File[] = [];
    for (let i = 0; i < chosen.length; i++) {
      const item = chosen[i];
      setProgress(`Downloading ${i + 1} of ${chosen.length}: ${item.name}`);
      const blob = await downloadDriveFile(token, item.id);
      files.push(new File([blob], item.name, { type: item.mimeType || blob.type || 'application/octet-stream' }));
    }
    await onImportFiles(files);
    setDriveSelected([]);
    setDriveOpen(false);
  };

  const uploadBackup = async () => {
    if (!primary) throw new Error('Connect a Google Drive account and choose it as primary first.');
    const token = await withDrive(primary);
    const root = await getOrCreateDriveFolder(token, 'ColorNest');
    const originalsFolder = await getOrCreateDriveFolder(token, 'Originals', root);
    const copiesFolder = await getOrCreateDriveFolder(token, 'Colored Copies', root);
    const pagesFolder = await getOrCreateDriveFolder(token, 'Coloring Pages', root);
    const manifestName = 'library-manifest.json';
    const manifest = {
      schemaVersion: 4,
      storageFormat: 'transparent-png',
      exportedAt: new Date().toISOString(),
      artworks: arts.map(({ image, psd, ...a }) => ({ ...a, mime: 'image/png', completed: a.isCompleted ?? false })),
    };
    setProgress('Uploading transparent PNG files…');
    for (let i = 0; i < arts.length; i++) {
      const a = arts[i];
      setProgress(`Uploading ${i + 1} of ${arts.length}: ${a.title}`);
      const transparentPng = await ensureTransparentPng(a.image, a.copy);
      const destination = a.copy ? copiesFolder : originalsFolder;
      const original = await uploadBlob(token, `${a.id}.png`, transparentPng, destination);
      if (!a.copy) {
        const segments = [a.category, a.subcategory, a.topic].map((value) => (value || '').trim()).filter(Boolean);
        let subjectFolder = pagesFolder;
        for (const segment of segments.length ? segments : ['Uncategorized']) {
          subjectFolder = await getOrCreateDriveFolder(token, segment, subjectFolder);
        }
        await createDriveShortcut(token, original.id, `${a.title}.png`, subjectFolder);
      }
    }
    setProgress('Writing library manifest…');
    await uploadBlob(token, manifestName, new Blob([JSON.stringify(manifest)], { type: 'application/json' }), root);
    setProgress('');
    onNotice(
      `Backed up ${arts.length} transparent PNG pages to ${primary}. Files are in ColorNest/Originals, with subject shortcuts under ColorNest/Coloring Pages.`,
    );
  };

  const restoreBackup = async () => {
    if (!primary) throw new Error('Choose a primary Google Drive account first.');
    const token = await withDrive(primary);
    const root = await getOrCreateDriveFolder(token, 'ColorNest');
    const files = await listDriveFolder(token, root, '');
    const originalsId = files.find(
      (f) => f.name === 'Originals' && f.mimeType === 'application/vnd.google-apps.folder',
    )?.id;
    const originals = originalsId ? await listDriveFolder(token, originalsId, '') : [];
    const copiesId = files.find(
      (f) => f.name === 'Colored Copies' && f.mimeType === 'application/vnd.google-apps.folder',
    )?.id;
    const copies = copiesId ? await listDriveFolder(token, copiesId, '') : [];
    const manifestFile = files
      .filter((f) => f.name === 'library-manifest.json')
      .sort((a, b) => (b.modifiedTime || '').localeCompare(a.modifiedTime || ''))[0];
    if (!manifestFile) throw new Error('No ColorNest library manifest was found in that Drive account.');
    const manifest = JSON.parse(await (await downloadDriveFile(token, manifestFile.id)).text());
    const images = new Map(
      [...originals, ...copies, ...files]
        .filter((f) => f.name.endsWith('.png') && f.mimeType !== 'application/vnd.google-apps.shortcut')
        .sort((a, b) => (a.modifiedTime || '').localeCompare(b.modifiedTime || ''))
        .map((f) => [f.name, f]),
    );
    const psds = new Map(
      [...originals, ...copies, ...files]
        .filter((f) => f.name.endsWith('.psd') && f.mimeType !== 'application/vnd.google-apps.shortcut')
        .map((f) => [f.name, f]),
    );
    const restored: Art[] = [];
    for (let i = 0; i < (manifest.artworks || []).length; i++) {
      const meta = manifest.artworks[i];
      setProgress(`Downloading ${i + 1} of ${manifest.artworks.length}: ${meta.title}`);
      const pngFile = images.get(`${meta.id}.png`);
      const psdFile = psds.get(`${meta.id}.psd`);
      if (!pngFile && !psdFile) continue;
      const image = pngFile
        ? await ensureTransparentPng(await downloadDriveFile(token, pngFile.id), Boolean(meta.copy))
        : await extractTransparentPngFromPsd(await downloadDriveFile(token, psdFile!.id));
      restored.push({
        ...meta,
        isCompleted: Boolean(meta.isCompleted ?? meta.completed ?? false),
        image,
        psd: undefined,
        mime: 'image/png',
      } as Art);
    }
    setProgress('');
    await onImport(restored);
    onNotice(`Restored ${restored.length} pages from Google Drive as transparent PNGs.`);
  };

  const openTransfer = () => {
    if (accounts.length < 2) {
      onNotice('Connect at least two Google accounts to transfer between them.');
      return;
    }
    const source = primary || accounts[0].email;
    const target = accounts.find((a) => a.email !== source)?.email || '';
    setTransferSource(source);
    setTransferTarget(target);
    setTransferOpen(true);
  };

  const executeTransfer = async () => {
    if (!transferSource || !transferTarget || transferSource === transferTarget) {
      throw new Error('Choose two different connected accounts.');
    }
    const sourceToken = await withDrive(transferSource);
    const targetToken = await withDrive(transferTarget);
    const sourceRoot = await getOrCreateDriveFolder(sourceToken, 'ColorNest');
    const targetRoot = await getOrCreateDriveFolder(targetToken, 'ColorNest');
    const sourceItems = await listDriveFolder(sourceToken, sourceRoot, '');
    const sourceOriginalsId = sourceItems.find(
      (f) => f.name === 'Originals' && f.mimeType === 'application/vnd.google-apps.folder',
    )?.id;
    const sourceCopiesId = sourceItems.find(
      (f) => f.name === 'Colored Copies' && f.mimeType === 'application/vnd.google-apps.folder',
    )?.id;
    const targetOriginals = await getOrCreateDriveFolder(targetToken, 'Originals', targetRoot);
    const targetCopies = await getOrCreateDriveFolder(targetToken, 'Colored Copies', targetRoot);

    const copyFiles = async (files: DriveBrowseItem[], parent: string, label: string) => {
      const plain = files.filter(
        (f) => f.mimeType !== 'application/vnd.google-apps.folder' && f.mimeType !== 'application/vnd.google-apps.shortcut',
      );
      for (let i = 0; i < plain.length; i++) {
        setProgress(`Copying ${label} ${i + 1} of ${plain.length}: ${plain[i].name}`);
        const blob = await downloadDriveFile(sourceToken, plain[i].id);
        await uploadBlob(targetToken, plain[i].name, blob, parent);
      }
    };

    const rootFiles = sourceItems.filter(
      (f) => f.mimeType !== 'application/vnd.google-apps.folder' && f.mimeType !== 'application/vnd.google-apps.shortcut',
    );
    await copyFiles(rootFiles, targetRoot, 'library files');
    if (sourceOriginalsId) {
      await copyFiles(await listDriveFolder(sourceToken, sourceOriginalsId, ''), targetOriginals, 'originals');
    }
    if (sourceCopiesId) {
      await copyFiles(await listDriveFolder(sourceToken, sourceCopiesId, ''), targetCopies, 'colored copies');
    }
    const manifestItem = rootFiles.find((f) => f.name === 'library-manifest.json');
    if (!manifestItem) {
      throw new Error('The source Google account does not contain a ColorNest library manifest.');
    }
    const manifest = JSON.parse(await (await downloadDriveFile(sourceToken, manifestItem.id)).text());
    const targetOriginalFiles = await listDriveFolder(targetToken, targetOriginals, '');
    const targetRootFiles = await listDriveFolder(targetToken, targetRoot, '');
    const originalsByName = new Map([...targetOriginalFiles, ...targetRootFiles].map((f) => [f.name, f]));
    const artworks = manifest.artworks || [];
    for (let i = 0; i < artworks.length; i++) {
      const a = artworks[i];
      if (a.copy) continue;
      const original = originalsByName.get(`${a.id}.png`) || originalsByName.get(`${a.id}.psd`);
      if (!original) continue;
      const ext = original.name.endsWith('.psd') ? '.psd' : '.png';
      setProgress(`Rebuilding subject shortcut ${i + 1} of ${artworks.length}: ${a.title}`);
      const segments = [a.category, a.subcategory, a.topic].map((v: string) => (v || '').trim()).filter(Boolean);
      let parent = await getOrCreateDriveFolder(targetToken, 'Coloring Pages', targetRoot);
      for (const segment of segments.length ? segments : ['Uncategorized']) {
        parent = await getOrCreateDriveFolder(targetToken, segment, parent);
      }
      await createDriveShortcut(targetToken, original.id, `${a.title || 'Artwork'}${ext}`, parent);
    }
    setProgress('');
    setTransferOpen(false);
    onNotice(
      `Transferred the ColorNest library from ${transferSource} to ${transferTarget}, including Originals and subject shortcuts. Source files were left untouched.`,
    );
  };

  const runAi = async (kind: 'tag' | 'palette') => {
    if (!aiArt) return;
    setBusy(kind === 'tag' ? 'Analyzing artwork' : 'Generating palette');
    try {
      const patch = kind === 'tag' ? await tagArtwork(aiArt) : { palette: await generatePalette(aiArt, paletteStyle) };
      const saved =
        kind === 'tag'
          ? { ...aiArt, ...patch, aiSuggestedTags: patch as Awaited<ReturnType<typeof tagArtwork>> }
          : { ...aiArt, ...patch };
      await onImport([saved]);
      await onRefresh();
      onNotice(kind === 'tag' ? 'Gemini artwork tags saved.' : 'Gemini palette saved.');
      setAiArt(null);
    } catch (e) {
      onNotice(e instanceof Error ? e.message : 'Gemini request failed.');
    } finally {
      setBusy('');
    }
  };

  const runBatchAi = async () => {
    const targets = arts.filter((a) => selectedAiIds.includes(a.id));
    if (!targets.length) return;
    setBusy('Batch AI scanning');
    const updated: Art[] = [];
    const failed: string[] = [];
    try {
      for (let i = 0; i < targets.length; i++) {
        const art = targets[i];
        setProgress(`Scanning ${i + 1} of ${targets.length}: ${art.title}`);
        try {
          const tags = await tagArtwork(art);
          updated.push({ ...art, ...tags, aiSuggestedTags: tags });
        } catch (e) {
          failed.push(`${art.title}: ${e instanceof Error ? e.message : 'AI scan failed'}`);
        }
      }
      if (updated.length) {
        setProgress('Saving scanned artwork…');
        await onImport(updated);
        await onRefresh();
      }
      setSelectedAiIds([]);
      onNotice(
        `Batch scan finished: ${updated.length} tagged, ${failed.length} failed.${
          failed.length ? ' Failed: ' + failed.slice(0, 4).join('; ') + (failed.length > 4 ? ' …' : '') : ''
        }`,
      );
    } catch (e) {
      onNotice(
        `Batch scan could not save its results: ${e instanceof Error ? e.message : 'Unknown error'}. ${updated.length} scanned pages may need another scan.`,
      );
    } finally {
      setBusy('');
      setProgress('');
    }
  };

  const act = async (label: string, fn: () => Promise<void>) => {
    setBusy(label);
    try {
      await fn();
    } catch (e) {
      onNotice(e instanceof Error ? e.message : 'The operation failed.');
    } finally {
      setBusy('');
      setProgress('');
    }
  };

  return (
    <div className="cloud-hub">
      <section className="settings-section">
        <h3>
          <ShieldCheck size={17} /> Google account &amp; cloud services
        </h3>
        <p>
          Link multiple Google accounts. Drive access tokens stay in memory for the active session and are refreshed when
          they expire; they are never written to browser storage.
        </p>
        {accounts.length === 0 ? (
          <p className="cloud-status">No Google Drive accounts connected.</p>
        ) : (
          accounts.map((a) => (
            <div className="cloud-account" key={a.email}>
              <div>
                <b>{a.name || a.email}</b>
                <small>
                  {a.email}
                  {primary === a.email ? ' · Primary account' : ''}
                </small>
              </div>
              <div className="cloud-account-actions">
                {primary !== a.email && <button onClick={() => saveAccounts(accounts, a.email)}>Make primary</button>}
                <button title="Disconnect account" onClick={() => removeAccount(a.email)}>
                  <Trash2 size={14} />
                </button>
              </div>
            </div>
          ))
        )}
        <div className="cloud-actions">
          <button className="button secondary" onClick={() => act('Connecting Google', addAccount)}>
            <UserPlus size={15} /> Add Google account
          </button>
          <button
            className="button secondary"
            onClick={() =>
              act('Checking Google', async () => {
                if (!primary) throw new Error('Choose a primary account first.');
                const token = await withDrive(primary);
                const f = await listColorNestFiles(token);
                onNotice(`Connected to Drive. Found ${f.length} files in ColorNest.`);
              })
            }
          >
            <HardDrive size={15} /> Check Drive
          </button>
        </div>
      </section>

      <section className="settings-section">
        <h3>
          <HardDrive size={17} /> Import from Google Drive
        </h3>
        <p>Browse your Drive folders and import PDFs or images directly into the ColorNest library.</p>
        <button
          className="button secondary"
          disabled={!primary || !!busy || driveLoading}
          onClick={() => act('Opening Google Drive', openDriveImport)}
        >
          <HardDrive size={15} /> Browse Drive
        </button>
        {driveOpen && (
          <div className="drive-import-panel">
            <div className="drive-breadcrumbs">
              {driveTrail.map((crumb, index) => (
                <button
                  key={crumb.id}
                  disabled={driveLoading}
                  onClick={() =>
                    act('Opening folder', async () => {
                      setDriveTrail(driveTrail.slice(0, index + 1));
                      await loadDriveFolder(crumb.id, '');
                    })
                  }
                >
                  {crumb.name}
                </button>
              ))}
            </div>
            <div className="cloud-actions">
              <input
                aria-label="Search Google Drive"
                placeholder="Search this folder…"
                value={driveQuery}
                onChange={(e) => setDriveQuery(e.target.value)}
              />
              <button
                className="button secondary"
                disabled={driveLoading}
                onClick={() => act('Searching Drive', () => loadDriveFolder(driveFolder, driveQuery))}
              >
                Search
              </button>
              <button
                className="button secondary"
                disabled={driveLoading}
                onClick={() => act('Refreshing Drive', () => loadDriveFolder(driveFolder, driveQuery))}
              >
                Refresh
              </button>
            </div>
            <div className="drive-import-list">
              {driveLoading ? (
                <small>Loading Google Drive…</small>
              ) : driveItems.length ? (
                driveItems.map((item) =>
                  item.mimeType === 'application/vnd.google-apps.folder' ? (
                    <button
                      className="drive-import-item"
                      key={item.id}
                      onClick={() =>
                        act('Opening folder', async () => {
                          setDriveTrail([...driveTrail, { id: item.id, name: item.name }]);
                          setDriveQuery('');
                          await loadDriveFolder(item.id, '');
                        })
                      }
                    >
                      📁 {item.name}
                    </button>
                  ) : item.mimeType === 'application/pdf' || item.mimeType.startsWith('image/') ? (
                    <label className="drive-import-item" key={item.id}>
                      <input
                        type="checkbox"
                        checked={driveSelected.includes(item.id)}
                        onChange={(e) =>
                          setDriveSelected((ids) =>
                            e.target.checked ? [...ids, item.id] : ids.filter((id) => id !== item.id),
                          )
                        }
                      />
                      <span>{item.name}</span>
                      <small>{item.mimeType === 'application/pdf' ? 'PDF' : 'Image'}</small>
                    </label>
                  ) : null,
                )
              ) : (
                <small>No accessible folders, PDFs, or images in this folder.</small>
              )}
            </div>
            <div className="cloud-actions">
              <button
                className="button primary"
                disabled={!driveSelected.length || !!busy || driveLoading}
                onClick={() => act('Importing from Google Drive', importDriveSelection)}
              >
                Import selected ({driveSelected.length})
              </button>
              <button
                className="button secondary"
                onClick={() => {
                  setDriveOpen(false);
                  setDriveSelected([]);
                }}
              >
                Close
              </button>
            </div>
            <small>Drive access is limited to files authorized for ColorNest by Google’s drive.file permission.</small>
          </div>
        )}
      </section>

      <section className="settings-section">
        <h3>
          <HardDrive size={17} /> Google Drive backup &amp; account transfer
        </h3>
        <p>
          Back up all artwork and metadata to the primary account, restore it in another browser, or copy the ColorNest
          folder contents between two connected accounts.
        </p>
        <div className="cloud-actions">
          <button className="button primary" disabled={!primary || !!busy} onClick={() => act('Backing up', uploadBackup)}>
            <Cloud size={15} /> Back up library
          </button>
          <button
            className="button secondary"
            disabled={!primary || !!busy}
            onClick={() => act('Restoring', restoreBackup)}
          >
            <ArrowDownToLine size={15} /> Restore library
          </button>
          <button className="button secondary" disabled={accounts.length < 2 || !!busy} onClick={openTransfer}>
            <ArrowLeftRight size={15} /> Transfer between accounts
          </button>
        </div>
        {transferOpen && accounts.length >= 2 && (
          <div className="drive-import-panel">
            <div className="detail-fields">
              <label>
                Source account
                <select value={transferSource} onChange={(e) => setTransferSource(e.target.value)}>
                  {accounts.map((a) => (
                    <option key={a.email} value={a.email}>
                      {a.email}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Destination account
                <select value={transferTarget} onChange={(e) => setTransferTarget(e.target.value)}>
                  {accounts
                    .filter((a) => a.email !== transferSource)
                    .map((a) => (
                      <option key={a.email} value={a.email}>
                        {a.email}
                      </option>
                    ))}
                </select>
              </label>
            </div>
            <div className="cloud-actions">
              <button
                className="button primary"
                disabled={!transferSource || !transferTarget || transferSource === transferTarget || !!busy}
                onClick={() => act('Transferring', executeTransfer)}
              >
                Start transfer
              </button>
              <button className="button secondary" onClick={() => setTransferOpen(false)}>
                Cancel
              </button>
            </div>
          </div>
        )}
      </section>

      <section className="settings-section">
        <h3>
          <Sparkles size={17} /> Gemini artwork tools
        </h3>
        <p>
          Analyze one page, generate a palette, or select multiple pages for sequential batch auto-tagging. Batch
          scanning continues past individual failures and reports which pages need another try.
        </p>
        <select
          className="cloud-art-select"
          value={aiArt?.id || ''}
          onChange={(e) => setAiArt(arts.find((a) => a.id === e.target.value) || null)}
        >
          <option value="">Choose a page for a palette or single scan</option>
          {arts.map((a) => (
            <option key={a.id} value={a.id}>
              {a.title}
            </option>
          ))}
        </select>
        <label className="cloud-palette-style">
          Palette style
          <select className="cloud-art-select" value={paletteStyle} onChange={(e) => setPaletteStyle(e.target.value)}>
            <option>Auto Match</option>
            <option>Cozy Pastel</option>
            <option>Vibrant Pop</option>
            <option>Earthy Natural</option>
            <option>Moody Jewel</option>
            <option>Warm Sunset</option>
          </select>
        </label>
        <div className="cloud-actions">
          <button
            className="button secondary"
            disabled={!aiArt || !!busy}
            onClick={() => act('Analyzing artwork', () => runAi('tag'))}
          >
            <Sparkles size={15} /> Auto-tag selected page
          </button>
          <button
            className="button secondary"
            disabled={!aiArt || !!busy}
            onClick={() => act('Generating palette', () => runAi('palette'))}
          >
            <Sparkles size={15} /> Generate AI palette
          </button>
        </div>
        <div className="cloud-actions" style={{ marginTop: 14 }}>
          <b>Batch scan pages</b>
          <button
            className="button secondary"
            disabled={!arts.length || !!busy}
            onClick={() => setSelectedAiIds(arts.map((a) => a.id))}
          >
            Select all ({arts.length})
          </button>
          <button
            className="button secondary"
            disabled={!selectedAiIds.length || !!busy}
            onClick={() => setSelectedAiIds([])}
          >
            Clear selection
          </button>
        </div>
        <div
          style={{
            maxHeight: 220,
            overflowY: 'auto',
            border: '1px solid var(--border, #ddd)',
            borderRadius: 8,
            padding: 10,
            marginTop: 8,
          }}
        >
          {arts.length ? (
            arts.map((a) => (
              <label
                key={a.id}
                style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '5px 2px', cursor: 'pointer' }}
              >
                <input
                  type="checkbox"
                  checked={selectedAiIds.includes(a.id)}
                  disabled={!!busy}
                  onChange={(e) =>
                    setSelectedAiIds((ids) =>
                      e.target.checked ? [...ids, a.id] : ids.filter((id) => id !== a.id),
                    )
                  }
                />
                <span>{a.title}</span>
              </label>
            ))
          ) : (
            <small>Import artwork to start scanning.</small>
          )}
        </div>
        <div className="cloud-actions">
          <button className="button primary" disabled={!selectedAiIds.length || !!busy} onClick={() => runBatchAi()}>
            <Sparkles size={15} /> Batch auto-tag {selectedAiIds.length ? `(${selectedAiIds.length})` : 'selected pages'}
          </button>
        </div>
      </section>

      {busy && (
        <div className="cloud-progress">
          <span className="spinner small" />
          <span>{progress || busy + '…'}</span>
        </div>
      )}

      <p className="cloud-footnote">
        <KeyRound size={13} /> OAuth consent is requested when needed. A valid session token is reused until it nears
        expiry; Drive uses read-only access to list existing files and <code>drive.file</code> to create or update
        ColorNest files. Your library stays local and in your own Google Drive.{' '}
        <a href="https://console.cloud.google.com/" target="_blank" rel="noreferrer">
          Google Cloud Console <ExternalLink size={11} />
        </a>
      </p>
    </div>
  );
}
