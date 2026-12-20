// Web Audio API Synthesizer for tactile mechanical feedback (no external assets required)
import { db } from './db';

class SoundFX {
  private ctx: AudioContext | null = null;
  private soundEnabled: boolean = true;

  constructor() {
    const saved = localStorage.getItem('routinix_sound_enabled') ?? localStorage.getItem('apex_sound_enabled');
    this.soundEnabled = saved !== 'false';
  }

  private initCtx() {
    if (!this.ctx && typeof window !== 'undefined') {
      const AudioCtx = window.AudioContext || (window as any).webkitAudioContext;
      if (AudioCtx) {
        this.ctx = new AudioCtx();
      }
    }
    if (this.ctx && this.ctx.state === 'suspended') {
      this.ctx.resume();
    }
  }

  public isEnabled(): boolean {
    // Native imports and shared settings can change while this instance lives.
    const saved = localStorage.getItem('routinix_sound_enabled') ?? localStorage.getItem('apex_sound_enabled');
    if (saved !== null) this.soundEnabled = saved !== 'false';
    return this.soundEnabled;
  }

  public setEnabled(enabled: boolean) {
    this.soundEnabled = enabled;
    try {
      localStorage.setItem('routinix_sound_enabled', String(enabled));
      db.settings.put({ key: 'soundEnabled', value: enabled }).catch(() => {});
    } catch {}
  }

  // Crisp mechanical tactile click (like Linear / Notion Calendar)
  public playClick() {
    if (!this.isEnabled()) return;
    try {
      this.initCtx();
      if (!this.ctx) return;

      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();

      osc.type = 'triangle';
      osc.frequency.setValueAtTime(140, this.ctx.currentTime);
      osc.frequency.exponentialRampToValueAtTime(320, this.ctx.currentTime + 0.04);

      gain.gain.setValueAtTime(0.12, this.ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, this.ctx.currentTime + 0.045);

      osc.connect(gain);
      gain.connect(this.ctx.destination);

      osc.start();
      osc.stop(this.ctx.currentTime + 0.05);
    } catch (e) {
      // AudioContext policy safe fallback
    }
  }

  // Soft subtle pop for completion
  public playComplete() {
    if (!this.isEnabled()) return;
    try {
      this.initCtx();
      if (!this.ctx) return;

      const now = this.ctx.currentTime;
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();

      osc.type = 'sine';
      osc.frequency.setValueAtTime(440, now); // A4
      osc.frequency.exponentialRampToValueAtTime(880, now + 0.08); // A5

      gain.gain.setValueAtTime(0.15, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.12);

      osc.connect(gain);
      gain.connect(this.ctx.destination);

      osc.start();
      osc.stop(now + 0.13);
    } catch (e) {
      // safe fallback
    }
  }
}

export const sound = new SoundFX();
