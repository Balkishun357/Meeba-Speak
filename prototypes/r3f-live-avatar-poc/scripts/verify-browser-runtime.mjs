import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PROTOTYPE_ROOT = path.resolve(__dirname, '..');
const DIST_DIR = path.resolve(PROTOTYPE_ROOT, 'dist');
const EVIDENCE_DIR = path.resolve(PROTOTYPE_ROOT, 'verification-evidence');

if (!fs.existsSync(EVIDENCE_DIR)) {
  fs.mkdirSync(EVIDENCE_DIR, { recursive: true });
}

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json',
  '.glb': 'model/gltf-binary',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.wav': 'audio/wav',
  '.ico': 'image/x-icon'
};

function startStaticServer(port = 4173) {
  return new Promise((resolve, reject) => {
    const server = http.createServer((req, res) => {
      try {
        const parsedUrl = new URL(req.url || '/', `http://localhost:${port}`);
        let filePath = path.join(DIST_DIR, decodeURIComponent(parsedUrl.pathname));

        if (fs.existsSync(filePath) && fs.statSync(filePath).isDirectory()) {
          filePath = path.join(filePath, 'index.html');
        }

        if (!fs.existsSync(filePath)) {
          // SPA fallback to index.html
          filePath = path.join(DIST_DIR, 'index.html');
        }

        const ext = path.extname(filePath).toLowerCase();
        const contentType = MIME_TYPES[ext] || 'application/octet-stream';
        const content = fs.readFileSync(filePath);

        res.writeHead(200, {
          'Content-Type': contentType,
          'Content-Length': content.length,
          'Cache-Control': 'no-cache, no-store, must-revalidate',
          'Access-Control-Allow-Origin': '*'
        });
        res.end(content);
      } catch (err) {
        res.writeHead(500, { 'Content-Type': 'text/plain' });
        res.end(`Internal Server Error: ${err.message}`);
      }
    });

    server.listen(port, () => {
      resolve(server);
    });
    server.on('error', reject);
  });
}

async function runBrowserVerification() {
  const PORT = 4173;
  console.log(`[Stage 1] Starting static preview server on port ${PORT}...`);
  const server = await startStaticServer(PORT);
  console.log(`[Stage 1] Preview server running at http://localhost:${PORT}/`);

  const { chromium } = await import('../node_modules/playwright/index.mjs');

  console.log('[Stage 1] Launching Chromium with WebGL/SwiftShader enabled...');
  const browser = await chromium.launch({
    headless: true,
    args: [
      '--no-sandbox',
      '--disable-setuid-sandbox',
      '--enable-webgl',
      '--use-gl=angle',
      '--use-angle=swiftshader',
      '--enable-unsafe-webgpu'
    ]
  });

  const browserVersion = browser.version();
  console.log(`[Stage 1] Browser: Chromium ${browserVersion}`);

  const results = {
    browserVersion,
    consoleErrors: [],
    consoleLogs: [],
    networkRequests: [],
    webglInfo: null,
    characterVisible: false,
    framingCorrect: false,
    canvasNonBlank: false,
    animationsTested: {},
    audioTests: {},
    perfMetrics: {},
    screenshots: []
  };

  try {
    const page = await browser.newPage({
      viewport: { width: 1280, height: 860 },
      deviceScaleFactor: 1
    });

    page.on('console', (msg) => {
      const text = `[${msg.type()}] ${msg.text()}`;
      results.consoleLogs.push(text);
      if (msg.type() === 'error') {
        results.consoleErrors.push(msg.text());
      }
    });

    page.on('pageerror', (err) => {
      results.consoleErrors.push(`[PAGE ERROR] ${err.message}`);
    });

    page.on('response', (res) => {
      results.networkRequests.push({
        url: res.url(),
        status: res.status(),
        contentType: res.headers()['content-type']
      });
    });

    console.log('[Stage 2] Navigating to prototype app...');
    const startTime = performance.now();
    await page.goto(`http://localhost:${PORT}/`, { waitUntil: 'networkidle' });

    // Wait for GLB to load and HUD overlay to show FPS
    console.log('[Stage 2] Waiting for GLB inspection and rendering...');
    await page.waitForSelector('.hud-overlay', { timeout: 15000 });
    await page.waitForFunction(() => {
      return document.body.innerText.includes('Meshes: 11');
    }, { timeout: 15000 });

    const loadDurationMs = Math.round(performance.now() - startTime);
    console.log(`[Stage 2] App initialized in ${loadDurationMs} ms`);

    // Give Three.js a few frames to render and stabilize
    await page.waitForTimeout(1000);

    // Verify canvas is non-blank by sampling pixels from the WebGL context
    const canvasAnalysis = await page.evaluate(() => {
      const canvas = document.querySelector('canvas');
      if (!canvas) return { found: false };
      const gl = canvas.getContext('webgl2') || canvas.getContext('webgl');
      if (!gl) return { found: true, webgl: false };

      // Sample a 50x50 block in the center (where the AI Coach face is framed)
      const width = gl.drawingBufferWidth;
      const height = gl.drawingBufferHeight;
      const pixels = new Uint8Array(50 * 50 * 4);
      gl.readPixels(
        Math.floor(width / 2) - 25,
        Math.floor(height / 2) - 25,
        50,
        50,
        gl.RGBA,
        gl.UNSIGNED_BYTE,
        pixels
      );

      // Check if pixels are different from background #e6f4f1 (r:230, g:244, b:241)
      let nonBgCount = 0;
      let total = 50 * 50;
      for (let i = 0; i < pixels.length; i += 4) {
        const r = pixels[i];
        const g = pixels[i + 1];
        const b = pixels[i + 2];
        const a = pixels[i + 3];
        // Distinguishable from #e6f4f1
        if (Math.abs(r - 230) > 10 || Math.abs(g - 244) > 10 || Math.abs(b - 241) > 10) {
          nonBgCount++;
        }
      }

      return {
        found: true,
        webgl: true,
        bufferWidth: width,
        bufferHeight: height,
        centerNonBgRatio: nonBgCount / total
      };
    });

    results.canvasNonBlank = canvasAnalysis.found && canvasAnalysis.centerNonBgRatio > 0.1;
    results.characterVisible = results.canvasNonBlank;
    console.log(`[Stage 2] Canvas pixel analysis:`, canvasAnalysis);

    // Extract DOM diagnostics and WebGL telemetry
    const initialDiag = await page.evaluate(() => {
      const telemetry = Array.from(document.querySelectorAll('.telemetry')).map((e) => e.textContent).join(' | ');
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      return { telemetry, hud };
    });
    console.log(`[Stage 2] HUD: ${initialDiag.hud}`);
    console.log(`[Stage 2] Telemetry: ${initialDiag.telemetry}`);

    // Capture Stage 2 Initial Render Screenshot
    const ss1Path = path.join(EVIDENCE_DIR, '01_initial_character_render.png');
    await page.screenshot({ path: ss1Path, fullPage: false });
    results.screenshots.push({ name: '01_initial_character_render.png', path: ss1Path });
    console.log(`[Stage 2] Captured screenshot: ${ss1Path}`);

    // STAGE 3: Facial Animation Verification
    console.log('[Stage 3] Testing facial animations...');

    // 1. Manual Mouth Open
    console.log('[Stage 3] Testing Open Mouth...');
    const openMouthBtn = page.getByRole('button', { name: 'Open Mouth' });
    await openMouthBtn.click();
    await page.waitForTimeout(400);

    const mouthOpenState = await page.evaluate(() => {
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      return {
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 3] Open Mouth jawOpen meter: ${mouthOpenState.jawVal}`);
    results.animationsTested.mouthOpen = parseFloat(mouthOpenState.jawVal) > 0.5;

    const ss2Path = path.join(EVIDENCE_DIR, '02_facial_mouth_open.png');
    await page.screenshot({ path: ss2Path });
    results.screenshots.push({ name: '02_facial_mouth_open.png', path: ss2Path });

    // 2. Manual Mouth Close
    console.log('[Stage 3] Testing Close Mouth...');
    const closeMouthBtn = page.getByRole('button', { name: 'Close Mouth' });
    await closeMouthBtn.click();
    await page.waitForTimeout(400);

    const mouthClosedState = await page.evaluate(() => {
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      return {
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 3] Close Mouth jawOpen meter: ${mouthClosedState.jawVal}`);
    results.animationsTested.mouthClosed = parseFloat(mouthClosedState.jawVal) < 0.05;

    // 3. Trigger Blink
    console.log('[Stage 3] Testing Trigger Blink...');
    const blinkBtn = page.getByRole('button', { name: 'Trigger Blink' });
    await blinkBtn.click();
    const blinkObserved = await page
      .waitForFunction(
        () => {
          const blinkMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
            m.textContent?.includes('eyeBlinkL')
          );
          const val = parseFloat(blinkMeter?.querySelector('.meter-val')?.textContent || '0');
          return val > 0.1 ? val : false;
        },
        { timeout: 2000 }
      )
      .catch(() => null);

    const blinkVal = blinkObserved ? await blinkObserved.jsonValue() : 0;
    console.log(`[Stage 3] Trigger Blink eyeBlinkL meter: ${blinkVal}`);
    results.animationsTested.blink = blinkVal > 0.1;
    const ss3Path = path.join(EVIDENCE_DIR, '03_facial_blink_pulse.png');
    await page.screenshot({ path: ss3Path });
    results.screenshots.push({ name: '03_facial_blink_pulse.png', path: ss3Path });

    // 4. Thinking State
    console.log('[Stage 3] Testing Thinking State...');
    const thinkingBtn = page.getByRole('button', { name: 'thinking', exact: true });
    await thinkingBtn.click();
    await page.waitForTimeout(500);

    const thinkingState = await page.evaluate(() => {
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      const pill = document.querySelector('.status-pill')?.textContent || '';
      const browMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('browOuterUp')
      );
      return {
        hud,
        pill,
        browVal: browMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 3] Thinking state HUD: ${thinkingState.hud}, Pill: ${thinkingState.pill}`);
    results.animationsTested.thinking =
      thinkingState.hud.includes('think_brief') && thinkingState.pill.includes('THINKING');
    const ss4Path = path.join(EVIDENCE_DIR, '04_state_thinking.png');
    await page.screenshot({ path: ss4Path });
    results.screenshots.push({ name: '04_state_thinking.png', path: ss4Path });

    // 5. Listening State
    console.log('[Stage 3] Testing Listening State...');
    const listeningBtn = page.getByRole('button', { name: 'listening', exact: true });
    await listeningBtn.click();
    await page.waitForTimeout(400);

    const listeningState = await page.evaluate(() => {
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      const pill = document.querySelector('.status-pill')?.textContent || '';
      return { hud, pill };
    });
    console.log(`[Stage 3] Listening state HUD: ${listeningState.hud}, Pill: ${listeningState.pill}`);
    results.animationsTested.listening =
      listeningState.hud.includes('idle_listen') && listeningState.pill.includes('LISTENING');

    // 6. Speaking state without audio (guarantees NO fake talking)
    console.log('[Stage 3] Testing Speaking state without audio (guarantees no fake talking)...');
    const speakingBtn = page.getByRole('button', { name: 'speaking', exact: true });
    await speakingBtn.click();
    await page.waitForTimeout(400);

    const speakingNoAudioState = await page.evaluate(() => {
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      return {
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00',
        hud
      };
    });
    console.log(`[Stage 3] Speaking without audio jawOpen: ${speakingNoAudioState.jawVal}, HUD: ${speakingNoAudioState.hud}`);
    results.animationsTested.noFakeSpeechWithoutAudio =
      parseFloat(speakingNoAudioState.jawVal) < 0.05 && speakingNoAudioState.hud.includes('idle_listen');

    // STAGE 4: Real Local Audio & Lip-Sync Tests
    console.log('[Stage 4] Testing local audio playback & lip-sync...');

    // 1. Play English synthetic test signal (24 kHz PCM16 chunks)
    console.log('[Stage 4] Testing EN Test Signal playback...');
    const enAudioBtn = page.getByRole('button', { name: 'EN Test Signal' });
    await enAudioBtn.click();
    // Wait for an active voiced syllable rather than snapping during a 100ms inter-word pause
    await page
      .waitForFunction(
        () => {
          const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
            m.textContent?.includes('jawOpen')
          );
          const val = parseFloat(jawMeter?.querySelector('.meter-val')?.textContent || '0');
          return val > 0.25;
        },
        { timeout: 1800 }
      )
      .catch(() => null);

    const enAudioMidPlay = await page.evaluate(() => {
      const telemetry = document.querySelector('.card:nth-of-type(2) .telemetry')?.textContent || '';
      const pill = document.querySelector('.status-pill')?.textContent || '';
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      const spreadMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('mouthSpread')
      );
      return {
        telemetry,
        pill,
        hud,
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00',
        spreadVal: spreadMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 4] EN Test Signal mid-play:`, enAudioMidPlay);
    results.audioTests.enAudioPlaying = enAudioMidPlay.pill.includes('SPEAKING');
    results.audioTests.enLipSyncActive = parseFloat(enAudioMidPlay.jawVal) > 0.25;

    const ss5Path = path.join(EVIDENCE_DIR, '05_audio_lip_sync_en.png');
    await page.screenshot({ path: ss5Path });
    results.screenshots.push({ name: '05_audio_lip_sync_en.png', path: ss5Path });

    // 2. Test Interruption during playback
    console.log('[Stage 4] Testing Audio Interruption...');
    const interruptBtn = page.getByRole('button', { name: 'Interrupt Audio' });
    await interruptBtn.click();
    await page.waitForTimeout(250);

    const interruptState = await page.evaluate(() => {
      const telemetry = document.querySelector('.card:nth-of-type(2) .telemetry')?.textContent || '';
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      return {
        telemetry,
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 4] Interruption state:`, interruptState);
    results.audioTests.interruptStopsSources = interruptState.telemetry.includes('Active sources: 0');
    results.audioTests.interruptClosesMouth = parseFloat(interruptState.jawVal) < 0.05;
    results.audioTests.enTelemetry = enAudioMidPlay.telemetry;
    results.audioTests.interruptTelemetry = interruptState.telemetry;

    const ss6Path = path.join(EVIDENCE_DIR, '06_audio_interrupted.png');
    await page.screenshot({ path: ss6Path });
    results.screenshots.push({ name: '06_audio_interrupted.png', path: ss6Path });

    // 3. Test Real Local Audio File Upload (WAV)
    console.log('[Stage 4] Testing real audio file upload (test_sample.wav)...');
    const wavPath = path.resolve(PROTOTYPE_ROOT, 'public/test_sample.wav');
    const fileChooserPromise = page.waitForEvent('filechooser');
    await page.getByRole('button', { name: 'Load Real Audio (WAV/MP3)' }).click();
    const fileChooser = await fileChooserPromise;
    await fileChooser.setFiles(wavPath);
    await page.waitForTimeout(600); // mid-playback of WAV

    const wavMidPlay = await page.evaluate(() => {
      const telemetry = document.querySelector('.card:nth-of-type(2) .telemetry')?.textContent || '';
      const pill = document.querySelector('.status-pill')?.textContent || '';
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      return {
        telemetry,
        pill,
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 4] WAV file mid-play:`, wavMidPlay);
    results.audioTests.realWavPlayback = wavMidPlay.telemetry.includes('Playing real audio file');
    results.audioTests.realWavLipSync = parseFloat(wavMidPlay.jawVal) > 0.2;

    const ss7Path = path.join(EVIDENCE_DIR, '07_real_wav_playback_lipsync.png');
    await page.screenshot({ path: ss7Path });
    results.screenshots.push({ name: '07_real_wav_playback_lipsync.png', path: ss7Path });

    // Wait for WAV to complete natural playback (2.0s duration)
    await page.waitForTimeout(2000);
    const wavFinished = await page.evaluate(() => {
      const telemetry = document.querySelector('.card:nth-of-type(2) .telemetry')?.textContent || '';
      const jawMeter = Array.from(document.querySelectorAll('.meter')).find((m) =>
        m.textContent?.includes('jawOpen')
      );
      return {
        telemetry,
        jawVal: jawMeter?.querySelector('.meter-val')?.textContent || '0.00'
      };
    });
    console.log(`[Stage 4] WAV natural end:`, wavFinished);
    results.audioTests.wavNaturalEndClosesMouth =
      wavFinished.telemetry.includes('Active sources: 0') && parseFloat(wavFinished.jawVal) < 0.05;

    // STAGE 5: Performance & Telemetry in Desktop Chromium
    console.log('[Stage 5] Measuring FPS & Memory...');
    await page.waitForTimeout(1000);
    const perfData = await page.evaluate(() => {
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      const fpsMatch = hud.match(/(\d+)\s*FPS/);
      const fps = fpsMatch ? parseInt(fpsMatch[1], 10) : 0;
      // Memory info if available
      const mem = window.performance?.memory
        ? {
            usedJSHeapSizeMb: Math.round((window.performance.memory.usedJSHeapSize / 1024 / 1024) * 10) / 10,
            totalJSHeapSizeMb: Math.round((window.performance.memory.totalJSHeapSize / 1024 / 1024) * 10) / 10
          }
        : null;

      const canvas = document.querySelector('canvas');
      const gl = canvas?.getContext('webgl2') || canvas?.getContext('webgl');
      const debug = gl?.getExtension('WEBGL_debug_renderer_info');
      const renderer = debug ? gl.getParameter(debug.UNMASKED_RENDERER_WEBGL) : 'unknown';
      const vendor = debug ? gl.getParameter(debug.UNMASKED_VENDOR_WEBGL) : 'unknown';

      return { fps, mem, renderer, vendor };
    });
    console.log(`[Stage 5] Performance telemetry:`, perfData);
    results.perfMetrics = perfData;

    // Mobile viewport simulation test (Pixel 7 framing check)
    console.log('[Stage 5] Testing responsive mobile framing (Pixel 7 viewport)...');
    await page.setViewportSize({ width: 393, height: 851 });
    await page.waitForTimeout(900);
    const mobileDiag = await page.evaluate(() => {
      const hud = document.querySelector('.hud-overlay')?.textContent || '';
      const canvasRect = document.querySelector('canvas')?.getBoundingClientRect();
      return {
        hud,
        docScrollWidth: document.documentElement.scrollWidth,
        docClientWidth: document.documentElement.clientWidth,
        canvasWidth: canvasRect ? Math.round(canvasRect.width) : 0,
        canvasRight: canvasRect ? Math.round(canvasRect.right) : 0
      };
    });
    results.framingCorrect =
      results.canvasNonBlank &&
      mobileDiag.docScrollWidth <= mobileDiag.docClientWidth &&
      mobileDiag.canvasRight <= mobileDiag.docClientWidth;
    const ss8Path = path.join(EVIDENCE_DIR, '08_mobile_viewport_pixel7.png');
    await page.screenshot({ path: ss8Path });
    results.screenshots.push({ name: '08_mobile_viewport_pixel7.png', path: ss8Path });
    console.log(`[Stage 5] Mobile viewport diag:`, mobileDiag);

    await page.close();
  } catch (err) {
    console.error('[FATAL ERROR during browser verification]:', err);
    results.fatalError = err.message;
  } finally {
    await browser.close();
    server.close();
  }

  // Save full JSON report
  const reportPath = path.join(EVIDENCE_DIR, 'verification_summary.json');
  fs.writeFileSync(reportPath, JSON.stringify(results, null, 2));
  console.log(`[Completed] Verification evidence saved to: ${EVIDENCE_DIR}`);
  return results;
}

runBrowserVerification()
  .then((res) => {
    console.log('\n================ VERIFICATION SUMMARY ================');
    console.log(`Browser: Chromium ${res.browserVersion}`);
    console.log(`Canvas non-blank: ${res.canvasNonBlank}`);
    console.log(`Character visible: ${res.characterVisible}`);
    console.log(`Console errors: ${res.consoleErrors.length}`);
    console.log(`Animations tested:`, res.animationsTested);
    console.log(`Audio tests:`, res.audioTests);
    console.log(`Performance:`, res.perfMetrics);
    console.log(`Screenshots generated: ${res.screenshots.length}`);
    console.log('======================================================\n');
  })
  .catch((e) => {
    console.error('Fatal execution error:', e);
    process.exit(1);
  });
