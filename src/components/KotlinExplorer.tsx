import React, { useMemo, useState } from 'react';
import { Check, Copy, FileCode2, Download } from 'lucide-react';
import { AndroidSourceFile } from '../utils/androidProjectFiles';

interface KotlinExplorerProps {
  files: AndroidSourceFile[];
  onDownloadZip: () => void;
}

const GROUPS: AndroidSourceFile['group'][] = [
  'Core Gameplay (Kotlin)',
  'Gradle & Manifest',
];

export const KotlinExplorer: React.FC<KotlinExplorerProps> = ({ files, onDownloadZip }) => {
  const [selectedId, setSelectedId] = useState<string>(() => files[0]?.id ?? '');
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const selectedFile = useMemo(
    () => files.find((f) => f.id === selectedId) ?? files[0],
    [files, selectedId]
  );

  const groupedFiles = useMemo(() => {
    return GROUPS.map((group) => ({
      group,
      items: files.filter((f) => f.group === group),
    })).filter((g) => g.items.length > 0);
  }, [files]);

  const handleCopy = async () => {
    if (!selectedFile) return;
    try {
      await navigator.clipboard.writeText(selectedFile.content);
      setCopiedId(selectedFile.id);
      setTimeout(() => setCopiedId(null), 1800);
    } catch {
      // Clipboard API unavailable
    }
  };

  if (!selectedFile) {
    return (
      <div className="rounded-xl border border-white/10 bg-[#101622] p-8 text-center text-sm text-slate-400">
        No Android source files loaded.
      </div>
    );
  }

  const lines = selectedFile.content.split('\n');

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
      <aside className="lg:col-span-4 rounded-xl border border-white/10 bg-[#101622] p-4">
        <div className="flex items-center justify-between gap-2 pb-3 mb-3 border-b border-white/10">
          <div>
            <h2 className="text-sm font-display font-semibold text-white">Android Project Tree</h2>
            <p className="text-xs text-slate-400 mt-0.5">
              {files.length} files · com.loopsmith.game
            </p>
          </div>
          <button
            type="button"
            onClick={onDownloadZip}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-cyan-400/15 hover:bg-cyan-400/25 text-cyan-300 text-xs font-medium transition-colors whitespace-nowrap shrink-0"
          >
            <Download className="w-3.5 h-3.5" />
            <span>ZIP</span>
          </button>
        </div>

        <div className="space-y-5 max-h-[620px] overflow-y-auto pr-1">
          {groupedFiles.map(({ group, items }) => (
            <div key={group}>
              <div className="text-xs font-medium text-slate-400 px-2 mb-1.5">{group}</div>
              <div className="space-y-1">
                {items.map((file) => {
                  const active = file.id === selectedFile.id;
                  return (
                    <button
                      key={file.id}
                      type="button"
                      onClick={() => setSelectedId(file.id)}
                      className={`w-full flex items-center justify-between gap-2 px-2.5 py-2 rounded-lg text-left text-xs transition-colors ${
                        active
                          ? 'bg-cyan-400/15 text-cyan-200 font-medium'
                          : 'text-slate-300 hover:bg-white/5 hover:text-white'
                      }`}
                    >
                      <span className="flex items-center gap-2 min-w-0">
                        <FileCode2 className="w-3.5 h-3.5 shrink-0 opacity-75" />
                        <span className="truncate font-mono">{file.displayName}</span>
                      </span>
                      <span className="font-mono text-[11px] text-slate-500 shrink-0 tabular-nums">
                        {file.lineCount}L
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      </aside>

      <section className="lg:col-span-8 rounded-xl border border-white/10 bg-[#101622] overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-4 px-5 py-3.5 border-b border-white/10 bg-[#0B101B]">
          <div className="min-w-0">
            <div className="font-mono text-sm font-semibold text-white truncate">
              {selectedFile.zipPath}
            </div>
            <div className="text-xs text-slate-400 mt-0.5">
              {selectedFile.summary} · {selectedFile.lineCount} lines
            </div>
          </div>

          <button
            type="button"
            onClick={handleCopy}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-white/10 bg-white/5 hover:bg-white/10 text-xs font-medium text-slate-200 transition-colors whitespace-nowrap shrink-0"
          >
            {copiedId === selectedFile.id ? (
              <>
                <Check className="w-3.5 h-3.5 text-emerald-400" />
                <span>Copied</span>
              </>
            ) : (
              <>
                <Copy className="w-3.5 h-3.5" />
                <span>Copy File</span>
              </>
            )}
          </button>
        </div>

        <div className="max-h-[650px] overflow-auto bg-[#080B12] p-4 text-xs leading-relaxed font-mono">
          <table className="w-full border-collapse">
            <tbody>
              {lines.map((line, idx) => (
                <tr key={idx} className="hover:bg-white/[0.03]">
                  <td className="select-none pr-4 text-right text-slate-600 w-10 align-top tabular-nums">
                    {idx + 1}
                  </td>
                  <td className="text-slate-200 whitespace-pre">{line || ' '}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
};
