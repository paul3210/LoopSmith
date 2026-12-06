import { useMemo, useState } from 'react';
import { Download } from 'lucide-react';
import { getAndroidProjectFiles } from './utils/androidProjectFiles';
import { buildZipBlob } from './utils/zipBuilder';
import { LoopSmithCanvas } from './components/LoopSmithCanvas';
import { KotlinExplorer } from './components/KotlinExplorer';
import { ArchitectureOverview } from './components/ArchitectureOverview';

type ActiveTab = 'arena' | 'source' | 'architecture';

export default function App() {
  const [activeTab, setActiveTab] = useState<ActiveTab>('arena');
  const androidFiles = useMemo(() => getAndroidProjectFiles(), []);

  const handleDownloadProject = () => {
    const blob = buildZipBlob(
      androidFiles.map((f) => ({
        path: `LoopSmith/${f.zipPath}`,
        content: f.content,
      }))
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'LoopSmith-Android-API36.zip';
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  return (
    <div className="min-h-screen bg-[#080B12] text-slate-100 flex flex-col">
      {/* Three-Zone Top Bar */}
      <header className="border-b border-white/10 bg-[#080B12]/95 sticky top-0 z-30 backdrop-blur-md">
        <div className="max-w-7xl mx-auto px-6 h-16 flex items-center justify-between gap-8">
          {/* Zone 1: Single text element wordmark */}
          <a
            href="#top"
            onClick={(e) => {
              e.preventDefault();
              setActiveTab('arena');
            }}
            className="text-xl font-display font-bold tracking-tight text-white whitespace-nowrap shrink-0"
          >
            LoopSmith
          </a>

          {/* Zone 2: Concise single-line nav links */}
          <nav className="flex items-center gap-6 text-sm font-medium">
            <button
              type="button"
              onClick={() => setActiveTab('arena')}
              className={`py-1 border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'arena'
                  ? 'border-cyan-400 text-white'
                  : 'border-transparent text-slate-400 hover:text-slate-100'
              }`}
            >
              Playable Arena
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('source')}
              className={`py-1 border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'source'
                  ? 'border-cyan-400 text-white'
                  : 'border-transparent text-slate-400 hover:text-slate-100'
              }`}
            >
              Kotlin Source
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('architecture')}
              className={`py-1 border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'architecture'
                  ? 'border-cyan-400 text-white'
                  : 'border-transparent text-slate-400 hover:text-slate-100'
              }`}
            >
              Architecture
            </button>
          </nav>

          {/* Zone 3: 1 primary action */}
          <div className="shrink-0">
            <button
              type="button"
              onClick={handleDownloadProject}
              className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-cyan-400 hover:bg-cyan-300 text-slate-950 text-xs font-semibold transition-colors whitespace-nowrap shrink-0"
            >
              <Download className="w-3.5 h-3.5" />
              <span>Download Project</span>
            </button>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main id="top" className="flex-1 max-w-7xl w-full mx-auto px-6 py-8">
        <div className="mb-7 flex flex-wrap items-end justify-between gap-4">
          <div>
            <h1 className="text-2xl sm:text-3xl font-display font-bold text-white text-balance">
              {activeTab === 'arena' && 'LoopSmith Interactive Arena & Kotlin Android Project'}
              {activeTab === 'source' && 'Complete Kotlin & Gradle Source Code'}
              {activeTab === 'architecture' && 'Android API 36 Engine Architecture'}
            </h1>
            <p className="mt-1.5 text-sm text-slate-400">
              Package com.loopsmith.game · Target API 36 · Min SDK 24 · JDK 17 · Hardware SurfaceView · Procedural AudioTrack PCM
            </p>
          </div>
        </div>

        {activeTab === 'arena' && <LoopSmithCanvas />}
        {activeTab === 'source' && (
          <KotlinExplorer files={androidFiles} onDownloadZip={handleDownloadProject} />
        )}
        {activeTab === 'architecture' && <ArchitectureOverview files={androidFiles} />}
      </main>
    </div>
  );
}
