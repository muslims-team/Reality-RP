package gg.realityrp.mod.phone;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.network.RealityRPNetworking;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real-time microphone capture and audio playback engine for RealityRP phone calls.
 * Captures 16kHz 16-bit mono PCM via javax.sound.sampled, encodes with G.711 mu-law (2:1)
 * for low-bandwidth transmission over realityrp:voice_frame, and plays partner audio live.
 */
public final class PhoneVoiceEngine {

    private static final float SAMPLE_RATE = 16000.0f;
    private static final AudioFormat AUDIO_FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    private static final int FRAME_SAMPLES = 320; // 20ms at 16kHz
    private static final int PCM_FRAME_BYTES = FRAME_SAMPLES * 2;

    private final AtomicBoolean active = new AtomicBoolean(false);
    private final BlockingQueue<byte[]> playbackQueue = new LinkedBlockingQueue<>(32);
    private volatile float micLevel = 0.0f;
    private volatile String audioStatus = "Idle";

    private Thread captureThread;
    private Thread playbackThread;
    private TargetDataLine micLine;
    private SourceDataLine speakerLine;

    public boolean isActive() {
        return active.get();
    }

    public float micLevel() {
        return micLevel;
    }

    public String audioStatus() {
        return audioStatus;
    }

    public synchronized void startCallAudio() {
        if (active.get()) return;
        active.set(true);
        playbackQueue.clear();
        micLevel = 0.0f;
        audioStatus = "Connecting audio...";

        playbackThread = new Thread(this::runPlaybackLoop, "realityrp-voice-playback");
        playbackThread.setDaemon(true);
        playbackThread.start();

        captureThread = new Thread(this::runCaptureLoop, "realityrp-voice-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    public synchronized void stopCallAudio() {
        active.set(false);
        micLevel = 0.0f;
        audioStatus = "Idle";
        playbackQueue.clear();

        if (micLine != null) {
            try {
                micLine.stop();
                micLine.close();
            } catch (Exception ignored) {
            }
            micLine = null;
        }
        if (speakerLine != null) {
            try {
                speakerLine.stop();
                speakerLine.flush();
                speakerLine.close();
            } catch (Exception ignored) {
            }
            speakerLine = null;
        }
        if (captureThread != null) {
            captureThread.interrupt();
            captureThread = null;
        }
        if (playbackThread != null) {
            playbackThread.interrupt();
            playbackThread = null;
        }
    }

    public void enqueueIncomingAudio(byte[] encodedFrame) {
        if (!active.get() || encodedFrame == null || encodedFrame.length == 0) return;
        if (playbackQueue.size() >= 28) {
            playbackQueue.poll(); // Drop oldest frame under network jitter to preserve low latency
        }
        playbackQueue.offer(encodedFrame);
    }

    private void runCaptureLoop() {
        TargetDataLine line = null;
        try {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, AUDIO_FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                audioStatus = "No supported microphone found";
                RealityRPClientMod.LOGGER.warn("RealityRP Voice: no supported TargetDataLine for 16kHz PCM");
                return;
            }
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(AUDIO_FORMAT, PCM_FRAME_BYTES * 4);
            line.start();
            this.micLine = line;
            audioStatus = "Live Microphone";

            byte[] pcmBuf = new byte[PCM_FRAME_BYTES];
            while (active.get() && !Thread.currentThread().isInterrupted()) {
                int read = line.read(pcmBuf, 0, pcmBuf.length);
                if (read <= 0) continue;

                RealitySettings settings = RealityRPClientMod.settings();
                if (settings != null && settings.micMuted()) {
                    micLevel = 0.0f;
                    continue;
                }

                // Compute peak amplitude & compress to G.711 mu-law
                int samples = read / 2;
                int peak = 0;
                byte[] encoded = new byte[samples];
                for (int i = 0; i < samples; i++) {
                    int lo = pcmBuf[i * 2] & 0xFF;
                    int hi = pcmBuf[i * 2 + 1];
                    short sample = (short) ((hi << 8) | lo);
                    int abs = Math.abs((int) sample);
                    if (abs > peak) peak = abs;
                    encoded[i] = encodeMuLaw(sample);
                }

                micLevel = Math.min(1.0f, peak / 14000.0f);
                // Light noise gate so dead silence doesn't flood packets
                if (peak > 120) {
                    RealityRPNetworking.sendVoiceFrame(encoded);
                }
            }
        } catch (LineUnavailableException e) {
            audioStatus = "Microphone busy / unavailable";
            RealityRPClientMod.LOGGER.warn("RealityRP Voice mic unavailable: {}", e.getMessage());
        } catch (Exception e) {
            if (active.get()) {
                audioStatus = "Mic stream error";
                RealityRPClientMod.LOGGER.warn("RealityRP Voice capture error: {}", e.getMessage());
            }
        } finally {
            if (line != null) {
                try {
                    line.stop();
                    line.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void runPlaybackLoop() {
        SourceDataLine line = null;
        try {
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, AUDIO_FORMAT);
            if (!AudioSystem.isLineSupported(info)) {
                RealityRPClientMod.LOGGER.warn("RealityRP Voice: no supported SourceDataLine for 16kHz PCM");
                return;
            }
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(AUDIO_FORMAT, PCM_FRAME_BYTES * 6);
            line.start();
            this.speakerLine = line;

            while (active.get() && !Thread.currentThread().isInterrupted()) {
                byte[] encoded = playbackQueue.take();
                RealitySettings settings = RealityRPClientMod.settings();
                float gain = settings != null ? (settings.masterVolume() * settings.voiceCallVolume()) : 1.0f;

                byte[] pcmOut = new byte[encoded.length * 2];
                for (int i = 0; i < encoded.length; i++) {
                    short decoded = decodeMuLaw(encoded[i]);
                    int scaled = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(decoded * gain)));
                    pcmOut[i * 2] = (byte) (scaled & 0xFF);
                    pcmOut[i * 2 + 1] = (byte) ((scaled >> 8) & 0xFF);
                }
                line.write(pcmOut, 0, pcmOut.length);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (active.get()) {
                RealityRPClientMod.LOGGER.warn("RealityRP Voice playback error: {}", e.getMessage());
            }
        } finally {
            if (line != null) {
                try {
                    line.stop();
                    line.flush();
                    line.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static String probeMicrophoneAvailability() {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, AUDIO_FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            return "No compatible microphone detected on this system.";
        }
        try (TargetDataLine testLine = (TargetDataLine) AudioSystem.getLine(info)) {
            testLine.open(AUDIO_FORMAT, PCM_FRAME_BYTES * 2);
            testLine.start();
            byte[] buf = new byte[PCM_FRAME_BYTES];
            int n = testLine.read(buf, 0, buf.length);
            testLine.stop();
            return n > 0 ? "Microphone ready (16kHz Voice Input OK)" : "Microphone opened (silent input)";
        } catch (Exception e) {
            return "Microphone unavailable: " + e.getMessage();
        }
    }

    // Standard ITU-T G.711 mu-law codec
    private static byte encodeMuLaw(short pcm) {
        final int BIAS = 0x84;
        final int CLIP = 32635;
        int sign = (pcm >> 8) & 0x80;
        int sample = pcm;
        if (sign != 0) sample = -sample;
        if (sample > CLIP) sample = CLIP;
        sample += BIAS;

        int exponent = 7;
        for (int expMask = 0x4000; (sample & expMask) == 0 && exponent > 0; exponent--, expMask >>= 1) {}
        int mantissa = (sample >> (exponent + 3)) & 0x0F;
        return (byte) ~(sign | (exponent << 4) | mantissa);
    }

    private static short decodeMuLaw(byte ulawByte) {
        int ulaw = ~ulawByte & 0xFF;
        int sign = ulaw & 0x80;
        int exponent = (ulaw >> 4) & 0x07;
        int mantissa = ulaw & 0x0F;
        int sample = ((mantissa << 3) + 0x84) << exponent;
        sample -= 0x84;
        return (short) (sign != 0 ? -sample : sample);
    }
}
