import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { CoachAvatarCanvas, RendererDiagnostics } from './components/CoachAvatarCanvas';
import { CoachAvatarState, NEUTRAL_BLENDSHAPES } from './avatar/avatarStateMachine';
import { GlbRigReport } from './avatar/rigInspector';
import { SingleContextAudioPlaybackEngine, PlaybackTelemetry } from './audio/playbackEngine';
import { generateSyntheticTestPcm24k } from './audio/spectralLipSync';
import { AudioWorkletMicCapture } from './audio/micCapture';
import {
  DEFAULT_GEMINI_LIVE_MODEL,
  EphemeralTokenPayload,
  GeminiLiveClient,
  GeminiLiveConnectionStatus
} from './live/geminiLiveClient';

const GLB_URL = '/avatars/ai_coach.glb';
const STABILITY_DURATION_SEC = 8 * 60;

interface TranscriptItem {
  id: number;
  speaker: 'child' | 'coach';
  text: string;
}

export function App() {
  const playbackEngine = useMemo(() => new SingleContextAudioPlaybackEngine(), []);
  const micCapture = useMemo(() => new AudioWorkletMicCapture(), []);
  const liveClient = useMemo(() => new GeminiLiveClient(), []);

  const [avatarState, setAvatarState] = useState<CoachAvatarState>('idle');
  const [manualBlinkNonce, setManualBlinkNonce] = useState(0);
  const [manualMouthOpen, setManualMouthOpen] = useState(false);
  const [resetPerfNonce, setResetPerfNonce] = useState(0);
  const [rigReport, setRigReport] = useState<GlbRigReport | null>(null);
  const [canvasError, setCanvasError] = useState<string | null>(null);
  const [diag, setDiag] = useState<RendererDiagnostics>({
    renderer: 'initializing',
    vendor: 'initializing',
    webglVersion: 'initializing',
    fps: 0,
    avgFps: 0,
    minFps: null,
    frameDrops: 0,
    jsHeapUsedMb: null,
    jsHeapTotalMb: null,
    initialDisplayMs: null,
    contextLost: false,
    contextLossCount: 0,
    lastBlendshapes: NEUTRAL_BLENDSHAPES,
    activeClip: 'idle_listen'
  });
  const [firstDisplayMs, setFirstDisplayMs] = useState<number | null>(null);
  const [consoleErrors, setConsoleErrors] = useState<string[]>([]);

  // Stage 2 audio state
  const [audioStatus, setAudioStatus] = useState('Idle (no active audio)');
  const [audioTelemetry, setAudioTelemetry] = useState<PlaybackTelemetry>(() =>
    playbackEngine.getTelemetry()
  );
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Stage 6 stability session state
  const [stabilityRunning, setStabilityRunning] = useState(false);
  const [stabilityElapsedSec, setStabilityElapsedSec] = useState(0);
  const [initialHeapMb, setInitialHeapMb] = useState<number | null>(null);
  const [exportStatus, setExportStatus] = useState<string | null>(null);
  const stabilityTimerRef = useRef<number | null>(null);
  const stabilityStartedAtRef = useRef<number | null>(null);
  const stabilityCycleIdxRef = useRef(0);

  // Stage 3 Gemini Live state
  const [tokenEndpoint, setTokenEndpoint] = useState('');
  const [connStatus, setConnStatus] = useState<GeminiLiveConnectionStatus>('disconnected');
  const [connDetail, setConnDetail] = useState('Stage 3 requires an approved backend ephemeral-token issuer.');
  const [micMuted, setMicMuted] = useState(false);
  const [transcript, setTranscript] = useState<TranscriptItem[]>([]);
  const nextTranscriptId = useRef(1);

  // Capture browser console errors visibly so nothing fails silently
  useEffect(() => {
    const origError = console.error;
    console.error = (...args: unknown[]) => {
      const msg = args.map((a) => (typeof a === 'string' ? a : String(a))).join(' ');
      setConsoleErrors((prev) => [...prev.slice(-4), msg.slice(0, 180)]);
      origError(...args);
    };
    return () => {
      console.error = origError;
    };
  }, []);

  // Sync playback engine state to avatar state
  useEffect(() => {
    playbackEngine.setOnPlaybackChange((playing) => {
      setAvatarState((cur) => {
        if (playing) return 'speaking';
        return cur === 'speaking' ? 'listening' : cur;
      });
      setAudioTelemetry(playbackEngine.getTelemetry());
    });

    const interval = window.setInterval(() => {
      setAudioTelemetry(playbackEngine.getTelemetry());
    }, 150);

    return () => {
      window.clearInterval(interval);
      if (stabilityTimerRef.current !== null) {
        window.clearInterval(stabilityTimerRef.current);
      }
      playbackEngine.interrupt();
    };
  }, [playbackEngine]);

  useEffect(() => {
    const handleUnload = () => {
      micCapture.stop();
      liveClient.disconnect();
      void playbackEngine.dispose();
    };
    window.addEventListener('beforeunload', handleUnload);
    return () => {
      window.removeEventListener('beforeunload', handleUnload);
    };
  }, [playbackEngine, micCapture, liveClient]);

  const handleDiagnostics = useCallback((next: RendererDiagnostics) => {
    setDiag(next);
    if (next.initialDisplayMs !== null) {
      setFirstDisplayMs((prev) => prev ?? next.initialDisplayMs);
    }
  }, []);

  const handlePlaySynthetic = useCallback(
    async (cadence: 'english' | 'hindi' | 'hinglish') => {
      try {
        setManualMouthOpen(false);
        playbackEngine.interrupt();
        await playbackEngine.ensureResumed();
        const pcm = generateSyntheticTestPcm24k(cadence, 2.4, 24_000);
        // Queue all 200 ms chunks synchronously after resume (zero microtask yield between chunks)
        const chunkBytes = 24_000 * 2 * 0.2;
        for (let offset = 0; offset < pcm.byteLength; offset += chunkBytes) {
          const len = Math.min(chunkBytes, pcm.byteLength - offset);
          playbackEngine.enqueuePcm16ChunkSync(new Uint8Array(pcm, offset, len), 24_000);
        }
        setAudioTelemetry(playbackEngine.getTelemetry());
        setAudioStatus(
          `Playing synthetic ${cadence.toUpperCase()} formant test signal (24 kHz PCM16, NOT recorded human voice)`
        );
      } catch (err) {
        setAudioStatus(`Audio error: ${err instanceof Error ? err.message : String(err)}`);
      }
    },
    [playbackEngine]
  );

  const handleAudioFileUpload = async (file: File | undefined) => {
    if (!file) return;
    try {
      setManualMouthOpen(false);
      const bytes = await file.arrayBuffer();
      await playbackEngine.playEncodedAudio(bytes);
      setAudioTelemetry(playbackEngine.getTelemetry());
      setAudioStatus(`Playing real audio file: ${file.name}`);
    } catch (err) {
      setAudioStatus(`Could not decode ${file.name}: ${err instanceof Error ? err.message : String(err)}`);
    }
  };

  const handleInterrupt = () => {
    playbackEngine.interrupt();
    setManualMouthOpen(false);
    setAvatarState('interrupted');
    setAudioStatus('Interrupted — all AudioBufferSourceNodes stopped immediately.');
    setAudioTelemetry(playbackEngine.getTelemetry());
    window.setTimeout(() => {
      setAvatarState((cur) => (cur === 'interrupted' ? 'listening' : cur));
    }, 350);
  };

  const handleResetMetrics = () => {
    playbackEngine.resetMetrics();
    setResetPerfNonce((n) => n + 1);
    setInitialHeapMb(diag.jsHeapUsedMb);
    setAudioTelemetry(playbackEngine.getTelemetry());
    setExportStatus('Metrics reset.');
  };

  const stopStabilitySession = useCallback(
    (reason: string) => {
      if (stabilityTimerRef.current !== null) {
        window.clearInterval(stabilityTimerRef.current);
        stabilityTimerRef.current = null;
      }
      stabilityStartedAtRef.current = null;
      setStabilityRunning(false);
      playbackEngine.interrupt();
      setAudioStatus(reason);
    },
    [playbackEngine]
  );

  const handleToggleStability = () => {
    if (stabilityRunning) {
      stopStabilitySession('Stability session stopped manually.');
      return;
    }
    playbackEngine.resetMetrics();
    setResetPerfNonce((n) => n + 1);
    setInitialHeapMb(diag.jsHeapUsedMb);
    setStabilityElapsedSec(0);
    stabilityCycleIdxRef.current = 0;
    stabilityStartedAtRef.current = Date.now();
    setStabilityRunning(true);

    const cadences: Array<'english' | 'hindi' | 'hinglish'> = ['english', 'hindi', 'hinglish'];
    void handlePlaySynthetic(cadences[0]);

    stabilityTimerRef.current = window.setInterval(() => {
      const startedAt = stabilityStartedAtRef.current;
      if (startedAt === null) return;
      const elapsedSec = Math.floor((Date.now() - startedAt) / 1000);
      setStabilityElapsedSec(elapsedSec);
      if (elapsedSec >= STABILITY_DURATION_SEC) {
        stopStabilitySession('Completed uninterrupted 8-minute stability session.');
        return;
      }
      if (!playbackEngine.isPlaying()) {
        stabilityCycleIdxRef.current = (stabilityCycleIdxRef.current + 1) % cadences.length;
        void handlePlaySynthetic(cadences[stabilityCycleIdxRef.current]);
      }
    }, 1000);
  };

  const handleCopyDiagnostics = async () => {
    const t = playbackEngine.getTelemetry();
    const payload = {
      capturedAt: new Date().toISOString(),
      userAgent: navigator.userAgent,
      deviceMemoryGb: (navigator as unknown as { deviceMemory?: number }).deviceMemory ?? null,
      hardwareConcurrency: navigator.hardwareConcurrency ?? null,
      viewport: { width: window.innerWidth, height: window.innerHeight, dpr: window.devicePixelRatio },
      renderer: {
        webglVersion: diag.webglVersion,
        vendor: diag.vendor,
        renderer: diag.renderer,
        contextLost: diag.contextLost,
        contextLossCount: diag.contextLossCount,
        initialDisplayMs: firstDisplayMs
      },
      performance: {
        currentFps: diag.fps,
        avgFps: diag.avgFps,
        minFps: diag.minFps,
        frameDropsOver40ms: diag.frameDrops,
        jsHeapUsedMb: diag.jsHeapUsedMb,
        jsHeapTotalMb: diag.jsHeapTotalMb,
        initialHeapMb,
        heapGrowthMb:
          diag.jsHeapUsedMb !== null && initialHeapMb !== null
            ? Math.round((diag.jsHeapUsedMb - initialHeapMb) * 10) / 10
            : null,
        stabilityElapsedSec
      },
      audioAndLipSync: t,
      consoleErrorCount: consoleErrors.length,
      consoleErrors
    };
    const json = JSON.stringify(payload, null, 2);
    try {
      await navigator.clipboard.writeText(json);
      setExportStatus('Copied diagnostics JSON to clipboard.');
    } catch {
      const blob = new Blob([json], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `meeba-avatar-diag-${Date.now()}.json`;
      a.click();
      URL.revokeObjectURL(url);
      setExportStatus('Downloaded diagnostics JSON file.');
    }
  };

  const handleStartConversation = async () => {
    const trimmed = tokenEndpoint.trim();
    if (!trimmed) {
      setConnStatus('error');
      setConnDetail('Blocked: No ephemeral token issuer URL configured. Permanent API keys are forbidden in browser JS.');
      return;
    }
    try {
      setConnStatus('connecting');
      setConnDetail('Requesting short-lived ephemeral token from configured issuer…');
      const res = await fetch(trimmed, { method: 'POST' });
      if (!res.ok) {
        throw new Error(`Token issuer returned HTTP ${res.status}`);
      }
      const tokenPayload = (await res.json()) as EphemeralTokenPayload;

      await micCapture.start({
        onPcm16Chunk: (chunk) => {
          liveClient.sendAudioChunk16k(chunk);
        },
        onError: (msg) => {
          setConnStatus('error');
          setConnDetail(msg);
        }
      });

      liveClient.connect(tokenPayload, {
        onStatusChange: (status, detail) => {
          setConnStatus(status);
          if (detail) setConnDetail(detail);
          if (status === 'ready') setAvatarState('listening');
          if (status === 'error') setAvatarState('error');
          if (status === 'closed' || status === 'disconnected') setAvatarState('disconnected');
        },
        onAudioChunk24k: (pcm) => {
          void playbackEngine.enqueuePcm16Chunk(pcm, 24_000);
        },
        onInterrupted: () => handleInterrupt(),
        onTurnComplete: () => {
          if (!playbackEngine.isPlaying()) setAvatarState('listening');
        },
        onTranscript: (speaker, text) => {
          setTranscript((prev) => [
            ...prev.slice(-11),
            { id: nextTranscriptId.current++, speaker, text }
          ]);
        },
        onGoAway: (timeLeft) => {
          setConnDetail(`Session expiring soon${timeLeft ? ` (${timeLeft})` : ''}.`);
        }
      });
    } catch (err) {
      micCapture.stop();
      setConnStatus('error');
      setConnDetail(err instanceof Error ? err.message : 'Failed to start conversation.');
    }
  };

  const handleEndConversation = () => {
    micCapture.stop();
    playbackEngine.interrupt();
    liveClient.disconnect();
    setAvatarState('idle');
    setConnStatus('disconnected');
    setConnDetail('Conversation ended; mic and playback stopped.');
  };

  const handleToggleMute = () => {
    const next = !micMuted;
    setMicMuted(next);
    micCapture.setMuted(next);
  };

  const bs = diag.lastBlendshapes;

  return (
    <div className="app-shell">
      <header className="top-bar">
        <div>
          <h1>Meeba Speak — 3D AI Coach PoC</h1>
          <p className="subtitle">
            Phase D.1 Isolated React Three Fiber Prototype • Temporary procedural GLB (not final production art)
          </p>
        </div>
        <span className={`status-pill status-${avatarState}`}>
          {avatarState.toUpperCase()}
        </span>
      </header>

      <main className="main-grid">
        <section className="avatar-stage">
          <div className="canvas-frame">
            {canvasError ? (
              <div className="avatar-error" role="alert">
                <strong>WebGL / GLB Error</strong>
                <p>{canvasError}</p>
              </div>
            ) : !rigReport ? (
              <div className="loading-badge">Loading ai_coach.glb…</div>
            ) : null}
            <CoachAvatarCanvas
              glbUrl={GLB_URL}
              avatarState={avatarState}
              manualBlinkNonce={manualBlinkNonce}
              manualMouthOpen={manualMouthOpen}
              resetPerfNonce={resetPerfNonce}
              playbackEngine={playbackEngine}
              onRigReport={setRigReport}
              onDiagnostics={handleDiagnostics}
              onError={setCanvasError}
            />
            <div className="hud-overlay">
              <span>{diag.fps} FPS</span>
              <span>{diag.activeClip}</span>
              {firstDisplayMs !== null && <span>Init: {firstDisplayMs} ms</span>}
            </div>
          </div>

          <div className="morph-meters">
            <Meter label="jawOpen" value={bs.jawOpen} />
            <Meter label="mouthFunnel" value={bs.mouthFunnel} />
            <Meter label="mouthSpread" value={bs.mouthSpread} />
            <Meter label="mouthClose" value={bs.mouthClose} />
            <Meter label="eyeBlinkL" value={bs.eyeBlinkLeft} />
            <Meter label="browOuterUp" value={bs.browOuterUp} />
          </div>
        </section>

        <aside className="controls-column">
          <section className="card">
            <h2>Stage 1 — 3D Rig &amp; State Checks</h2>
            <div className="btn-row">
              <button onClick={() => setManualBlinkNonce((n) => n + 1)}>Trigger Blink</button>
              <button
                className={manualMouthOpen ? 'active' : ''}
                onClick={() => setManualMouthOpen((v) => !v)}
              >
                {manualMouthOpen ? 'Close Mouth' : 'Open Mouth'}
              </button>
            </div>
            <div className="btn-row">
              {(['idle', 'listening', 'thinking', 'speaking'] as CoachAvatarState[]).map((st) => (
                <button
                  key={st}
                  className={avatarState === st ? 'active' : ''}
                  onClick={() => {
                    setManualMouthOpen(false);
                    setAvatarState(st);
                  }}
                >
                  {st}
                </button>
              ))}
            </div>
          </section>

          <section className="card">
            <h2>Stage 2 — Single-AudioContext Lip-Sync</h2>
            <p className="note">
              Spectral/energy analysis (<code>wawa-lipsync@0.0.2</code> excluded: creates its own private AudioContext).
              Not phoneme-accurate.
            </p>
            <div className="btn-row">
              <button onClick={() => void handlePlaySynthetic('english')}>EN Test Signal</button>
              <button onClick={() => void handlePlaySynthetic('hindi')}>HI Test Signal</button>
              <button onClick={() => void handlePlaySynthetic('hinglish')}>Hinglish Test Signal</button>
            </div>
            <div className="btn-row">
              <button onClick={() => fileInputRef.current?.click()}>Load Real Audio (WAV/MP3)</button>
              <button className="danger" onClick={handleInterrupt}>Interrupt Audio</button>
              <input
                ref={fileInputRef}
                type="file"
                accept="audio/*"
                hidden
                onChange={(e) => void handleAudioFileUpload(e.target.files?.[0])}
              />
            </div>
            <p className="telemetry">
              {audioStatus}<br />
              Active sources: <strong>{audioTelemetry.activeSources}</strong> • FFT: <strong>{audioTelemetry.activeFftSize}</strong> (smooth {audioTelemetry.smoothingTimeConstant})<br />
              Audio→Mouth offset: <strong>{audioTelemetry.lastAudioStartOffsetMs !== null ? `${audioTelemetry.lastAudioStartOffsetMs} ms` : 'n/a'}</strong>{' '}
              (median: <strong>{audioTelemetry.offsetMedianMs !== null ? `${audioTelemetry.offsetMedianMs} ms` : 'n/a'}</strong>,{' '}
              worst: <strong>{audioTelemetry.offsetWorstMs !== null ? `${audioTelemetry.offsetWorstMs} ms` : 'n/a'}</strong>,{' '}
              n={audioTelemetry.offsetSamples}, clock: {audioTelemetry.offsetClockSource})<br />
              Base/Output latency: <strong>{audioTelemetry.baseLatencyMs !== null ? `${audioTelemetry.baseLatencyMs} ms` : 'n/a'}</strong> /{' '}
              <strong>{audioTelemetry.outputLatencyMs !== null ? `${audioTelemetry.outputLatencyMs} ms` : 'n/a'}</strong><br />
              Interrupt→Audio stop: <strong>{audioTelemetry.lastInterruptStopMs !== null ? `${audioTelemetry.lastInterruptStopMs} ms` : 'n/a'}</strong> •{' '}
              Interrupt→Mouth close: <strong>{audioTelemetry.interruptToMouthCloseMs !== null ? `${audioTelemetry.interruptToMouthCloseMs} ms` : 'n/a'}</strong>
            </p>
          </section>

          <section className="card">
            <h2>Stage 3 — Gemini Live ({DEFAULT_GEMINI_LIVE_MODEL})</h2>
            <p className="note">
              Connection: <strong>{connStatus}</strong> — {connDetail}
            </p>
            <input
              className="text-input"
              type="url"
              value={tokenEndpoint}
              onChange={(e) => setTokenEndpoint(e.target.value)}
              placeholder="Backend ephemeral token URL (e.g., https://…/issueLiveToken)"
            />
            <div className="btn-row">
              <button className="primary" onClick={() => void handleStartConversation()}>
                Start Conversation
              </button>
              <button onClick={handleToggleMute}>{micMuted ? 'Unmute Mic' : 'Mute Mic'}</button>
              <button className="danger" onClick={handleEndConversation}>End Conversation</button>
            </div>
            {transcript.length > 0 && (
              <div className="transcript-box">
                {transcript.map((item) => (
                  <div key={item.id}>
                    <strong>{item.speaker === 'coach' ? 'Coach' : 'You'}:</strong> {item.text}
                  </div>
                ))}
              </div>
            )}
          </section>

          <section className="card">
            <h2>Diagnostics, Perf &amp; 8-Min Stability</h2>
            <div className="btn-row">
              <button className={stabilityRunning ? 'danger' : ''} onClick={handleToggleStability}>
                {stabilityRunning
                  ? `Stop Stability (${Math.floor(stabilityElapsedSec / 60)}:${String(stabilityElapsedSec % 60).padStart(2, '0')} / 8:00)`
                  : 'Start 8-Min Stability'}
              </button>
              <button onClick={handleResetMetrics}>Reset Metrics</button>
              <button onClick={() => void handleCopyDiagnostics()}>Copy Diagnostics JSON</button>
            </div>
            {exportStatus && <p className="note">{exportStatus}</p>}
            <p className="telemetry">
              WebGL: {diag.renderer} ({diag.webglVersion}) • Context lost: {String(diag.contextLost)} (count: {diag.contextLossCount})<br />
              FPS: <strong>{diag.fps}</strong> • Avg: <strong>{diag.avgFps}</strong> • Min: <strong>{diag.minFps ?? 'n/a'}</strong> • Drops (&gt;40ms): <strong>{diag.frameDrops}</strong><br />
              JS Heap: <strong>{diag.jsHeapUsedMb !== null ? `${diag.jsHeapUsedMb} / ${diag.jsHeapTotalMb ?? '?'} MB` : 'n/a'}</strong>
              {initialHeapMb !== null && diag.jsHeapUsedMb !== null
                ? ` (Δ ${(diag.jsHeapUsedMb - initialHeapMb).toFixed(1)} MB)`
                : ''}<br />
              {rigReport ? (
                <>
                  Meshes: {rigReport.meshCount} • Verts: {rigReport.vertexCount} • Tris: {rigReport.triangleCount}<br />
                  Bones ({rigReport.boneNames.length}): {rigReport.boneNames.slice(0, 6).join(', ')}…<br />
                  Morphs ({rigReport.morphTargetNames.length}): {rigReport.morphTargetNames.join(', ')}<br />
                  Clips ({rigReport.animationClips.length}): {rigReport.animationClips.map((c) => c.name).join(', ')}
                </>
              ) : (
                'Waiting for GLB inspection…'
              )}
            </p>
            {consoleErrors.length > 0 && (
              <div className="console-errors">
                <strong>Console Errors ({consoleErrors.length}):</strong>
                {consoleErrors.map((e, i) => (
                  <div key={i}>{e}</div>
                ))}
              </div>
            )}
          </section>
        </aside>
      </main>
    </div>
  );
}

function Meter({ label, value }: { label: string; value: number }) {
  return (
    <div className="meter">
      <span>{label}</span>
      <div className="meter-track">
        <div className="meter-fill" style={{ width: `${Math.round(value * 100)}%` }} />
      </div>
      <span className="meter-val">{value.toFixed(2)}</span>
    </div>
  );
}

export default App;
