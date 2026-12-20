package app.ledger.twa;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native counterpart of src/audio.ts, usable without opening the app. */
final class WidgetSound {
    private static final int SAMPLE_RATE = 48000;

    private WidgetSound() {}

    // Called on the repository's worker after the habit write has committed.
    static void play(Context context, boolean completed, Runnable finished) {
        Playback playback = new Playback(finished);
        try {
            if (!isEnabled(context)) {
                playback.finish();
                return;
            }
            short[] samples = synthesize(completed);
            playback.track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            // Match Web Audio's media volume; never change volume
                            // or request focus away from another audio player.
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.length * 2).build();
            if (playback.track.getState() == AudioTrack.STATE_UNINITIALIZED
                    || playback.track.write(samples, 0, samples.length) != samples.length) {
                throw new IllegalStateException("Could not prepare the widget sound");
            }
            playback.track.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override public void onMarkerReached(AudioTrack track) { playback.finish(); }
                @Override public void onPeriodicNotification(AudioTrack track) {}
            }, playback.handler);
            playback.track.setNotificationMarkerPosition(samples.length);
            // Some audio routes never deliver a marker. Bound both resource
            // lifetime and the broadcast's pending result in that case.
            playback.handler.postDelayed(playback.cleanup, 1500);
            playback.track.play();
        } catch (Exception error) {
            Log.w("WidgetSound", "Could not play habit feedback", error);
            playback.finish();
        }
    }

    private static boolean isEnabled(Context context) throws Exception {
        LedgerDao records = LedgerDatabase.get(context).records();
        LedgerRecord setting = records.find("settings", "soundEnabled");
        if (setting != null) return new JSONObject(setting.json).optBoolean("value", true);
        // Older installations may only have the preference in the imported
        // browser settings. An explicit Room setting always takes precedence.
        LedgerRecord imported = records.find("_meta", "browserPreferences");
        if (imported == null) return true;
        JSONObject preferences = new JSONObject(imported.json);
        return !"false".equals(preferences.optString("routinix_sound_enabled",
                preferences.optString("apex_sound_enabled", "true")));
    }

    private static short[] synthesize(boolean completed) {
        short[] samples = new short[(int) (SAMPLE_RATE * (completed ? 0.13 : 0.05))];
        for (int index = 0; index < samples.length; index++) {
            double time = (double) index / SAMPLE_RATE;
            // Dashboard plays the mechanical click on every change, with the
            // soft completion pop layered on a transition to completed.
            double value = 0;
            if (time < 0.05) {
                double phase = phase(time, 140, 320, 0.04);
                double triangle = 2 / Math.PI * Math.asin(Math.sin(phase));
                value += triangle * 0.12 * Math.pow(0.001 / 0.12, Math.min(time, 0.045) / 0.045);
            }
            if (completed) {
                value += Math.sin(phase(time, 440, 880, 0.08))
                        * 0.15 * Math.pow(0.001 / 0.15, Math.min(time, 0.12) / 0.12);
            }
            samples[index] = (short) Math.round(value * Short.MAX_VALUE);
        }
        return samples;
    }

    // Integrate the same exponential frequency ramps used by Web Audio, then
    // keep the final frequency for the rest of the sound's decay.
    private static double phase(double time, double start, double end, double ramp) {
        double rate = Math.log(end / start) / ramp;
        double cycles = start * Math.expm1(rate * Math.min(time, ramp)) / rate;
        return 2 * Math.PI * (cycles + end * Math.max(0, time - ramp));
    }

    private static final class Playback {
        final Handler handler = new Handler(Looper.getMainLooper());
        final AtomicBoolean done = new AtomicBoolean();
        final Runnable finished;
        final Runnable cleanup = this::finish;
        AudioTrack track;

        Playback(Runnable finished) { this.finished = finished; }

        void finish() {
            if (!done.compareAndSet(false, true)) return;
            handler.removeCallbacks(cleanup);
            try {
                if (track != null) track.release();
            } finally {
                finished.run();
            }
        }
    }
}
