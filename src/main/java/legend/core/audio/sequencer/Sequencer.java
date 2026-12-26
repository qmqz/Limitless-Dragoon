package legend.core.audio.sequencer;

import legend.core.audio.AudioSource;
import legend.core.audio.EffectsOverTimeGranularity;
import legend.core.audio.InterpolationPrecision;
import legend.core.audio.PitchResolution;
import legend.core.audio.sequencer.assets.BackgroundMusic;
import legend.core.audio.sequencer.assets.InstrumentLayer;
import legend.core.audio.sequencer.assets.sequence.Command;
import legend.core.audio.sequencer.assets.sequence.bgm.BreathChange;
import legend.core.audio.sequencer.assets.sequence.bgm.DataEntry;
import legend.core.audio.sequencer.assets.sequence.bgm.DataEntryLsb;
import legend.core.audio.sequencer.assets.sequence.bgm.DataEntryMsb;
import legend.core.audio.sequencer.assets.sequence.bgm.EndOfTrack;
import legend.core.audio.sequencer.assets.sequence.bgm.KeyOff;
import legend.core.audio.sequencer.assets.sequence.bgm.KeyOn;
import legend.core.audio.sequencer.assets.sequence.bgm.ModulationChange;
import legend.core.audio.sequencer.assets.sequence.bgm.PanChange;
import legend.core.audio.sequencer.assets.sequence.bgm.PitchBendChange;
import legend.core.audio.sequencer.assets.sequence.bgm.ProgramChange;
import legend.core.audio.sequencer.assets.sequence.bgm.TempoChange;
import legend.core.audio.sequencer.assets.sequence.bgm.VolumeChange;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALCapabilities;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import static legend.core.audio.Constants.ENGINE_SAMPLE_RATE;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;
import static org.lwjgl.openal.EXTFloat32.AL_FORMAT_STEREO_FLOAT32;

public final class Sequencer extends AudioSource {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Sequencer.class);
  private static final Marker SEQUENCER_MARKER = MarkerManager.getMarker("SEQUENCER");

  /** 8 buffers of 1/60s, i.e. 133ms */
  private static final int BUFFER_COUNT = 8;
  private static final int MAX_ZERO_DELTA_COMMANDS_PER_TICK = 1024;
  private static final float SOFT_CLIP_THRESHOLD = 0.9f;
  // TODO switch between mono and stereo
  private final boolean stereo;
  private EffectsOverTimeGranularity effectsOverTimeGranularity;
  private final LookupTables lookupTables;
  private final Voice[] voices;
  private int playingVoices;
  private final float[] voiceOutputBuffer = new float[2];
  private final float[] voiceReverbBuffer = new float[2];
  // TODO consider making this variable length for mono, but it might be better to simply always playback as stereo, just with down mixing
  private final float[] outputBuffer;
  private final short[] outputBuffer16;
  private boolean useFloat32;

  private final Reverberizer reverb = new Reverberizer();

  private float playerVolume = 1.0f;
  private float engineVolumeLeft = 0.5f;
  private float engineVolumeRight = 0.5f;
  private Fading fading = Fading.NONE;
  private float fadeInVolume;
  private float fadeOutVolumeLeft;
  private float fadeOutVolumeRight;
  private int fadeTime;
  private int fadeCounter;

  private boolean volumeChanging;
  private float newVolume;
  private float oldVolume;
  private int volumeChangingTimeTotal;
  private int volumeChangingTimeRemaining;

  private final Map<Class<? extends Command>, Consumer<? super Command>> commandCallbacks = createCommandCallbacks(this);

  private BackgroundMusic backgroundMusic;
  private int samplesToProcess;
  private double samplesToProcessFraction;
  private boolean paused;

  public Sequencer(final boolean stereo, final int voiceCount, final InterpolationPrecision bitDepth, final PitchResolution pitchResolution, final EffectsOverTimeGranularity effectsGranularity) {
    super(BUFFER_COUNT);

    final int bufferLength = (ENGINE_SAMPLE_RATE / 60) * 2;
    this.outputBuffer = new float[bufferLength];
    this.outputBuffer16 = new short[bufferLength];

    this.stereo = stereo;

    this.lookupTables = new LookupTables(bitDepth, pitchResolution);
    this.effectsOverTimeGranularity = effectsGranularity;

    this.voices = new Voice[voiceCount];

    for(int voice = 0; voice < this.voices.length; voice++) {
      this.voices[voice] = new Voice(voice, this.lookupTables);
    }

    VoiceCounter.changeInterpolationPrecision(bitDepth);
    VoiceCounter.changeEffectsOverTimeGranularity(effectsGranularity);

    this.reverb.setConfig(3);
  }

  @Override
  protected void init() {
    super.init();
    final ALCapabilities capabilities = AL.getCapabilities();
    this.useFloat32 = capabilities != null && capabilities.AL_EXT_FLOAT32;
    if(!this.useFloat32) {
      LOGGER.info(SEQUENCER_MARKER, "AL_EXT_FLOAT32 not supported; falling back to AL_FORMAT_STEREO16");
    }
  }

  @Override
  protected String getUnderrunName() {
    return "music";
  }

  public void setPlayerVolume(final float volume) {
    this.playerVolume = volume;
  }

  @Override
  public void tick() {
    int samplePosition = 0;
    for(int effect = 0; effect < this.effectsOverTimeGranularity.scale; effect++) {
      for(int sample = 0; sample < this.effectsOverTimeGranularity.samples; sample++, samplePosition += 2) {
        // playingVoices always equals the number of used voices, so there's nothing to clear when it's 0
        if(this.playingVoices != 0) {
          this.clearFinishedVoices();
        }

        if(!this.paused) {
          this.tickSequence();
        }

        this.voiceOutputBuffer[0] = 0;
        this.voiceOutputBuffer[1] = 0;

        this.voiceReverbBuffer[0] = 0;
        this.voiceReverbBuffer[1] = 0;

        for(final Voice voice : this.voices) {
          voice.tick(this.voiceOutputBuffer, this.voiceReverbBuffer);
        }

        this.reverb.processReverb(this.voiceReverbBuffer[0], this.voiceReverbBuffer[1]);

        final float left = softClip((this.voiceOutputBuffer[0] + this.reverb.getOutputLeft()) * this.engineVolumeLeft * this.playerVolume);
        final float right = softClip((this.voiceOutputBuffer[1] + this.reverb.getOutputRight()) * this.engineVolumeRight * this.playerVolume);

        if(this.useFloat32) {
          this.outputBuffer[samplePosition    ] = left;
          this.outputBuffer[samplePosition + 1] = right;
        } else {
          this.outputBuffer16[samplePosition    ] = (short)Math.round(left * Short.MAX_VALUE);
          this.outputBuffer16[samplePosition + 1] = (short)Math.round(right * Short.MAX_VALUE);
        }
      }

      this.handleVolumeChanging();

      this.handleFadeInOut();

      for(final Voice voice : this.voices) {
        voice.handleModulation();
      }
    }

    if(this.useFloat32) {
      this.bufferOutput(AL_FORMAT_STEREO_FLOAT32, this.outputBuffer, ENGINE_SAMPLE_RATE);
    } else {
      this.bufferOutput(AL_FORMAT_STEREO16, this.outputBuffer16, ENGINE_SAMPLE_RATE);
    }

    super.tick();
  }

  private static float softClip(final float sample) {
    if(!Float.isFinite(sample)) {
      return 0.0f;
    }

    if(sample > SOFT_CLIP_THRESHOLD) {
      final float headroom = 1.0f - SOFT_CLIP_THRESHOLD;
      return SOFT_CLIP_THRESHOLD + headroom * (float)Math.tanh((sample - SOFT_CLIP_THRESHOLD) / headroom);
    }

    if(sample < -SOFT_CLIP_THRESHOLD) {
      final float headroom = 1.0f - SOFT_CLIP_THRESHOLD;
      return -(SOFT_CLIP_THRESHOLD + headroom * (float)Math.tanh((-sample - SOFT_CLIP_THRESHOLD) / headroom));
    }

    return sample;
  }

  private void clearFinishedVoices() {
    for(final Voice voice : this.voices) {
      if(!voice.isUsed() || !voice.isFinished()) {
        continue;
      }

      if(this.playingVoices > 0) {
        this.playingVoices--;
      }

      final int finishedPriority = voice.getPriorityOrder();
      for(final Voice otherVoice : this.voices) {
        if(otherVoice.isUsed() && otherVoice.getPriorityOrder() > finishedPriority) {
          otherVoice.setPriorityOrder(otherVoice.getPriorityOrder() - 1);
        }
      }

      voice.clear();
    }
  }

  private void tickSequence() {
    if(this.backgroundMusic == null) {
      return;
    }

    // The sample that dispatched the preceding event already counts toward
    // its delta. A one-sample delay must fire on this very next sample.
    if(this.samplesToProcess > 0 && --this.samplesToProcess > 0) {
      return;
    }

    int zeroDeltaIterations = 0;
    while(this.samplesToProcess == 0) {
      if(zeroDeltaIterations++ >= MAX_ZERO_DELTA_COMMANDS_PER_TICK) {
        LOGGER.warn(SEQUENCER_MARKER, "Exceeded max zero-delta commands (%d) in a single sample; yielding tick", MAX_ZERO_DELTA_COMMANDS_PER_TICK);
        return;
      }

      final Command command = this.backgroundMusic.getNextCommand();
      if(command == null) {
        LOGGER.warn(SEQUENCER_MARKER, "Encountered null sequence command; stopping sequence");
        this.backgroundMusic = null;
        return;
      }

      final Consumer<? super Command> callback = this.commandCallbacks.get(command.getClass());
      if(callback != null) {
        callback.accept(command);
      }

      if(this.backgroundMusic == null) {
        return;
      }

      final double deltaTicks = Math.max(0.0, command.getDeltaTime());
      final double samplesPerTick = this.backgroundMusic.getSamplesPerTick();
      final double exactSamples = Double.isFinite(samplesPerTick) && samplesPerTick > 0.0
        ? deltaTicks * samplesPerTick + this.samplesToProcessFraction
        : 0.0;
      final int wholeSamples = (int)exactSamples;

      if(wholeSamples > 0) {
        this.samplesToProcess = wholeSamples;
        this.samplesToProcessFraction = exactSamples - wholeSamples;

        if(this.backgroundMusic.handleRepeat()) {
          this.samplesToProcess = 0;
          this.samplesToProcessFraction = 0.0;
        }
      } else {
        this.samplesToProcess = 0;
        this.samplesToProcessFraction = exactSamples;

        if(deltaTicks != 0.0 && this.backgroundMusic.handleRepeat()) {
          this.samplesToProcessFraction = 0.0;
        }
      }
    }

    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Delta Time %d samples", this.samplesToProcess);
    }
  }

  private void keyOff(final KeyOff keyOff) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Key Off Channel: %d Note: %d", keyOff.getChannel().getIndex(), keyOff.getNote());
    }

    for(final Voice voice : this.voices) {
      if(voice.isUsed() && voice.getChannel() == keyOff.getChannel() && voice.getNote() == keyOff.getNote()) {
        voice.keyOff();
      }
    }
  }

  private void keyOn(final KeyOn keyOn) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Key On Channel: %d, Note %d, Velocity: %d", keyOn.getChannel().getIndex(), keyOn.getNote(), keyOn.getVelocity());
    }

    if(keyOn.getChannel().getVolume() == 0) {
      return;
    }

    if(keyOn.getChannel().getInstrument() == null) {
      return;
    }

    for(final InstrumentLayer layer : keyOn.getChannel().getInstrument().getLayers(keyOn.getNote())) {
      final Voice voice = this.selectVoice();
      if(voice == null) {
        return;
      }

      voice.keyOn(keyOn.getChannel(), keyOn.getChannel().getInstrument(), layer, keyOn.getNote(), this.backgroundMusic.getVelocityVolume(keyOn.getVelocity()), this.backgroundMusic.getBreathControls(), this.playingVoices - 1);
    }
  }

  private Voice selectVoice() {
    for(final Voice voice : this.voices) {
      if(!voice.isUsed()) {
        this.playingVoices++;
        return voice;
      }
    }

    final int voiceIndex = this.findLowestPriorityOldestVoice();
    if(voiceIndex == -1) {
      return null;
    }

    final int stolenPriority = this.voices[voiceIndex].getPriorityOrder();
    for(final Voice voice : this.voices) {
      if(voice.isUsed() && stolenPriority < voice.getPriorityOrder()) {
        voice.setPriorityOrder(voice.getPriorityOrder() - 1);
      }
    }

    return this.voices[voiceIndex];
  }

  private int findLowestPriorityOldestVoice() {
    int bestIndex = -1;
    VoicePriority bestPriority = null;
    int oldestOrder = Integer.MAX_VALUE;

    for(int i = 0; i < this.voices.length; i++) {
      final Voice candidate = this.voices[i];
      if(!candidate.isUsed()) {
        continue;
      }

      final VoicePriority candidatePriority = candidate.getPriority();
      final int candidateOrder = candidate.getPriorityOrder();
      final int tierCompare = bestPriority == null ? -1 : candidatePriority.compareTo(bestPriority);
      if(tierCompare < 0 || (tierCompare == 0 && candidateOrder < oldestOrder)) {
        bestPriority = candidatePriority;
        oldestOrder = candidateOrder;
        bestIndex = i;
      }
    }

    return bestIndex;
  }

  private void modulation(final ModulationChange modulationChange) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Control Change Modulation Channel: %d Modulation: %d", modulationChange.getChannel().getIndex(), modulationChange.getModulation());
    }

    modulationChange.apply();

    // TODO modulation could probably be straight up taken from channel
    for(final Voice voice : this.voices) {
      if(voice.isUsed() && voice.getChannel() == modulationChange.getChannel()) {
        voice.setModulation(modulationChange.getModulation());
      }
    }
  }

  private void breath(final BreathChange breathChange) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Control Change Breath Control Channel: %d Breath: %d", breathChange.getChannel().getIndex(), breathChange.getBreath());
    }

    breathChange.apply();
  }

  private void volume(final VolumeChange volumeChange) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Control Change Volume Channel: %d Volume: %s", volumeChange.getChannel().getIndex(), volumeChange.getVolume());
    }

    volumeChange.apply(this.backgroundMusic.getVolume());

    for(final Voice voice : this.voices) {
      if(voice.isUsed() && voice.getChannel() == volumeChange.getChannel()) {
        voice.updateVolume();
      }
    }
  }

  private void pan(final PanChange panChange) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Control Change Pan Channel: %d Pan: %d", panChange.getChannel().getIndex(), panChange.getPan());
    }

    panChange.apply(this.stereo);

    for(final Voice voice : this.voices) {
      if(voice.isUsed() && voice.getChannel() == panChange.getChannel()) {
        voice.updateVolume();
      }
    }
  }

  private void programChange(final ProgramChange programChange) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Program Change Pan Channel: %d Instrument: %d", programChange.getChannel().getIndex(), programChange.getInstrumentIndex());
    }

    programChange.apply();
  }

  private void pitchBend(final PitchBendChange pitchBend) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Pitch Bend Channel: %d, Pitch Bend: %d", pitchBend.getChannel().getIndex(), pitchBend.getPitchAmount());
    }

    pitchBend.apply();

    for(final Voice voice : this.voices) {
      if(voice.isUsed() && voice.getChannel() == pitchBend.getChannel()) {
        voice.updateSampleRate();
      }
    }
  }

  void dataEntry(final DataEntry dataEntry) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Data entry NRPN: %d Value: %d", this.backgroundMusic.getNrpn(), dataEntry.getValue());
    }

    final int value = dataEntry.getValue();

    switch(this.backgroundMusic.getNrpn()) {
      case 0x00 -> {
        this.backgroundMusic.setRepeatCount(value);
        return;
      }
      case 0x04 -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Attack (linear)");
      case 0x05 -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Attack (exponential)");
      case 0x06 -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Decay shift");
      case 0x07 -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Sustain level");
      case 0x08 -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Sustain (linear)");
      case 0x09 -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Sustain (exponential)");
      case 0x0a -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Release (linear)");
      case 0x0b -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Release (exponential)");
      case 0x0c -> LOGGER.warn(SEQUENCER_MARKER, "Unimplemented Data Entry - Sustain direction");
      case 0x0f -> this.setReverbConfig(value);
      case 0x10 -> this.setReverbVolume(value, value);
      default -> LOGGER.error(SEQUENCER_MARKER, "Unknown Data entry NRPN: 0x%x", this.backgroundMusic.getNrpn());
    }
  }

  void dataEntryLsb(final DataEntryLsb dataEntryLsb) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Data Entry LSB Value: 0x%x", dataEntryLsb.getValue());
    }

    this.backgroundMusic.dataEntryLsb(dataEntryLsb.getValue());
  }

  void dataEntryMsb(final DataEntryMsb dataEntryMsb) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Data Entry MSB Value: 0x%x", dataEntryMsb.getValue());
    }

    this.backgroundMusic.dataEntryMsb(dataEntryMsb.getValue());
  }

  private void changeTempo(final TempoChange tempoChange) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug(SEQUENCER_MARKER, "Tempo change: %d", tempoChange.getTempo());
    }

    this.backgroundMusic.setTempo(tempoChange.getTempo());
  }

  public void setReverbConfig(final int config) {
    this.reverb.setConfig(config);
  }

  public void setReverbVolume(final int reverbVolumeLeft, final int reverbVolumeRight) {
    this.reverb.setVolume(reverbVolumeLeft / 128.0f, reverbVolumeRight / 128.0f);
  }

  private void endOfTrack(final EndOfTrack endOfTrack) {
    if(!this.backgroundMusic.rewind()) {
      this.backgroundMusic = null;
    }
  }

  public void setMainVolume(final int left, final int right) {
    // Stop any volume changes over time (can happen when running at high speed)
    this.fading = Fading.NONE;

    this.engineVolumeLeft = left >= 0x80 ? 1 : left / 256.0f;
    this.engineVolumeRight = right >= 0x80 ? 1 : right / 256.0f;
  }

  private void handleFadeInOut() {
    if(this.fading == Fading.NONE) {
      return;
    }

    if(this.fadeCounter >= this.fadeTime) {
      if(this.fading == Fading.FADE_IN) {
        this.engineVolumeLeft = this.fadeInVolume;
        this.engineVolumeRight = this.fadeInVolume;
      } else if(this.fading == Fading.FADE_OUT) {
        this.engineVolumeLeft = 0.0f;
        this.engineVolumeRight = 0.0f;
      }

      this.fading = Fading.NONE;
      this.fadeCounter = 0;
      return;
    }

    switch(this.fading) {
      case FADE_IN -> {
        final float volume = (this.fadeInVolume * this.fadeCounter) / this.fadeTime;
        this.fadeCounter++;
        this.engineVolumeLeft = volume;
        this.engineVolumeRight = volume;
      }
      case FADE_OUT -> {
        final float volumeLeft = (this.fadeOutVolumeLeft * (this.fadeTime - this.fadeCounter)) / this.fadeTime;
        final float volumeRight = (this.fadeOutVolumeRight * (this.fadeTime - this.fadeCounter)) / this.fadeTime;
        this.fadeCounter++;
        this.engineVolumeLeft = volumeLeft;
        this.engineVolumeRight = volumeRight;
      }
    }
  }

  private void handleVolumeChanging() {
    if(!this.volumeChanging)  {
      return;
    }

    // TODO this need more of a systemic fix
    if(this.backgroundMusic == null) {
      this.volumeChanging = false;
      this.volumeChangingTimeRemaining = 0;
      return;
    }

    if(this.volumeChangingTimeRemaining <= 0 || this.volumeChangingTimeTotal <= 0) {
      this.volumeChanging = false;
      this.volumeChangingTimeRemaining = 0;
      this.backgroundMusic.setVolume(this.newVolume);
      this.updateActiveVoiceVolumes();
      return;
    }

    this.backgroundMusic.setVolume(this.newVolume + (this.oldVolume - this.newVolume) * this.volumeChangingTimeRemaining / this.volumeChangingTimeTotal);
    this.volumeChangingTimeRemaining--;

    this.updateActiveVoiceVolumes();
  }

  private void updateActiveVoiceVolumes() {
    for(final Voice voice : this.voices) {
      if(voice.isUsed()) {
        voice.updateVolume();
      }
    }
  }

  public void fadeIn(final int time, final int volume) {
    this.fadeInVolume = volume / 256.0f;
    this.fadeCounter = 0;

    if(time <= 0) {
      this.fadeTime = 0;
      this.fading = Fading.NONE;
      this.engineVolumeLeft = this.fadeInVolume;
      this.engineVolumeRight = this.fadeInVolume;
      return;
    }

    this.fadeTime = time * this.effectsOverTimeGranularity.scale;
    this.fading = Fading.FADE_IN;
  }

  public void fadeOut(final int time) {
    if(!this.isActive() || time <= 0) {
      this.fadeTime = 0;
      this.fadeCounter = 0;
      this.fading = Fading.NONE;
      this.engineVolumeLeft = 0.0f;
      this.engineVolumeRight = 0.0f;
      return;
    }

    this.fadeTime = time * this.effectsOverTimeGranularity.scale;
    this.fadeOutVolumeLeft = this.engineVolumeLeft;
    this.fadeOutVolumeRight = this.engineVolumeRight;
    this.fadeCounter = 0;
    this.fading = Fading.FADE_OUT;
  }

  public int getSongId() {
    if(this.backgroundMusic == null) {
      return -1;
    }

    return this.backgroundMusic.getSongId();
  }

  public void loadBackgroundMusic(final BackgroundMusic backgroundMusic) {
    this.volumeChanging = false;
    this.backgroundMusic = backgroundMusic;
    this.samplesToProcess = 0;
    this.samplesToProcessFraction = 0.0;
  }

  public void unloadMusic() {
    this.stopSequence();
    this.volumeChanging = false;
    this.backgroundMusic = null;
    this.samplesToProcess = 0;
    this.samplesToProcessFraction = 0.0;
  }

  public boolean isPlaying() {
    return !this.paused && this.backgroundMusic != null;
  }

  public void startSequence() {
    this.paused = false;

    if(!this.isActive()) {
      this.setActive(true);
      this.samplesToProcess = 0;
      this.samplesToProcessFraction = 0.0;
    }
  }

  public void stopSequence() {
    for(final Voice voice : this.voices) {
      voice.clear();
    }

    this.playingVoices = 0;
    this.paused = true;
  }

  public int getSequenceVolume() {
    if(this.backgroundMusic == null) {
      return 0;
    }

    return Math.round(this.backgroundMusic.getVolume() * 0x80);
  }

  public int setSequenceVolume(final int volume) {
    if(this.backgroundMusic == null) {
      return -1;
    }

    // Stop any volume changes over time (can happen when running at high speed)
    this.volumeChanging = false;

    final float oldVolume = this.backgroundMusic.getVolume();

    this.backgroundMusic.setVolume(volume / 128.0f);
    this.updateActiveVoiceVolumes();

    return Math.round(oldVolume * 0x80);
  }

  public int changeSequenceVolumeOverTime(final int volume, final int time) {
    if(this.backgroundMusic == null) {
      return -1;
    }

    if(time <= 0) {
      return this.setSequenceVolume(volume);
    }

    this.volumeChanging = true;
    this.newVolume = volume / 128.0f;
    this.oldVolume = this.backgroundMusic.getVolume();
    this.volumeChangingTimeTotal = time * this.effectsOverTimeGranularity.scale;
    this.volumeChangingTimeRemaining = time * this.effectsOverTimeGranularity.scale;

    return Math.round(this.oldVolume * 0x80);
  }

  public int getVolumeOverTimeFlags() {
    int flags = 0;

    if(this.volumeChanging) {
      if(this.newVolume < this.oldVolume) {
        flags |= 0x4;
      } else {
        flags |= 0x8;
      }
    }

    return flags;
  }

  /** This isn't thread safe and should never be called from outside the Audio Thread synchronized block */
  public void changePitchResolution(final PitchResolution pitchResolution) {
    this.lookupTables.changePitchResolution(pitchResolution);
  }

  /** This isn't thread safe and should never be called from outside the Audio Thread synchronized block */
  public void changeEffectsOverTimeGranularity(final EffectsOverTimeGranularity effectsGranularity) {
    final int oldScale = this.effectsOverTimeGranularity.scale;

    this.effectsOverTimeGranularity = effectsGranularity;
    VoiceCounter.changeEffectsOverTimeGranularity(effectsGranularity);

    this.scaleTimeValues(oldScale, effectsGranularity.scale);
  }

  private void scaleTimeValues(final double oldScale, final double newScale) {
    this.fadeCounter = (int)Math.round(this.fadeCounter * (newScale / oldScale));
    this.fadeTime = (int)Math.round(this.fadeTime * (newScale / oldScale));
    this.volumeChangingTimeRemaining = (int)Math.round(this.volumeChangingTimeRemaining * (newScale / oldScale));
    this.volumeChangingTimeTotal = (int)Math.round(this.volumeChangingTimeTotal * (newScale / oldScale));
  }

  /** This isn't thread safe and should never be called from outside the Audio Thread synchronized block */
  public void changeInterpolationBitDepth(final InterpolationPrecision interpolationPrecision) {
    this.lookupTables.changeInterpolationPrecision(interpolationPrecision);

    VoiceCounter.changeInterpolationPrecision(interpolationPrecision);
  }

  private static Map<Class<? extends Command>, Consumer<? super Command>> createCommandCallbacks (final Sequencer instance) {
    final Map<Class<? extends Command>, Consumer<? super Command>> map = new HashMap<>();

    map.put(KeyOff.class, wrapCommand(KeyOff.class, instance::keyOff));
    map.put(KeyOn.class, wrapCommand(KeyOn.class, instance::keyOn));
    map.put(ModulationChange.class, wrapCommand(ModulationChange.class, instance::modulation));
    map.put(BreathChange.class, wrapCommand(BreathChange.class, instance::breath));
    map.put(DataEntry.class, wrapCommand(DataEntry.class, instance::dataEntry));
    map.put(VolumeChange.class, wrapCommand(VolumeChange.class, instance::volume));
    map.put(PanChange.class, wrapCommand(PanChange.class, instance::pan));
    map.put(DataEntryLsb.class, wrapCommand(DataEntryLsb.class, instance::dataEntryLsb));
    map.put(DataEntryMsb.class, wrapCommand(DataEntryMsb.class, instance::dataEntryMsb));
    map.put(ProgramChange.class, wrapCommand(ProgramChange.class, instance::programChange));
    map.put(PitchBendChange.class, wrapCommand(PitchBendChange.class, instance::pitchBend));
    map.put(TempoChange.class, wrapCommand(TempoChange.class, instance::changeTempo));
    map.put(EndOfTrack.class, wrapCommand(EndOfTrack.class, instance::endOfTrack));

    return map;
  }

  private static <T extends Command> Consumer<Command> wrapCommand(final Class<T> type, final Consumer<T> handler) {
    return command -> handler.accept(type.cast(command));
  }
}
