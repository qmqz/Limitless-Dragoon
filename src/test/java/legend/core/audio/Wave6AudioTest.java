package legend.core.audio;

import legend.core.audio.MusicOverrideSource.LoopPoints;
import legend.core.audio.sequencer.Sequencer;
import legend.core.audio.sequencer.SoundBankEntry;
import legend.game.unpacker.FileData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave6AudioTest {
  @TempDir
  Path tempDir;

  @Test
  void adpcmHelperDecodeShiftMasksAndRemapsInvalidRanges() {
    for(int range = 0; range <= 12; range++) {
      assertEquals(range, AdpcmHelper.decodeShift(range), "valid range " + range);
      assertEquals(range, AdpcmHelper.decodeShift(0x70 | range), "upper nibble masked for range " + range);
    }

    assertEquals(9, AdpcmHelper.decodeShift(13));
    assertEquals(9, AdpcmHelper.decodeShift(14));
    assertEquals(9, AdpcmHelper.decodeShift(15));
    assertEquals(9, AdpcmHelper.decodeShift(0x7d));
    assertEquals(9, AdpcmHelper.decodeShift(0xfe));
    assertEquals(9, AdpcmHelper.decodeShift(0xff));
  }

  @Test
  void adpcmHelperClampSampleRespectsSigned16BitBounds() {
    assertEquals(Short.MIN_VALUE, AdpcmHelper.clampSample(Integer.MIN_VALUE));
    assertEquals(Short.MIN_VALUE, AdpcmHelper.clampSample(-100_000));
    assertEquals(Short.MIN_VALUE, AdpcmHelper.clampSample(-32_768));
    assertEquals((short)-1234, AdpcmHelper.clampSample(-1234));
    assertEquals((short)0, AdpcmHelper.clampSample(0));
    assertEquals((short)1234, AdpcmHelper.clampSample(1234));
    assertEquals(Short.MAX_VALUE, AdpcmHelper.clampSample(32_767));
    assertEquals(Short.MAX_VALUE, AdpcmHelper.clampSample(100_000));
    assertEquals(Short.MAX_VALUE, AdpcmHelper.clampSample(Integer.MAX_VALUE));
  }

  @Test
  void soundBankEntryClampsSamplesUpdatesHistoryAndRemapsShift() throws Exception {
    final SoundBankEntry entry = new SoundBankEntry();
    final Field oldField = SoundBankEntry.class.getDeclaredField("old");
    final Field olderField = SoundBankEntry.class.getDeclaredField("older");
    oldField.setAccessible(true);
    olderField.setAccessible(true);

    // Filter 4 (positive feedback 122, -60), shift 0 (left shift 12), repeated +7 nibbles -> overflows without clamping
    final byte[] loudPositive = new byte[16];
    loudPositive[0] = 0x40;
    loudPositive[1] = 0x07; // hold index 0 so we decode block 0 directly
    for(int i = 2; i < 16; i++) {
      loudPositive[i] = 0x77;
    }

    final float[] samples = new float[31];
    entry.load(loudPositive);
    entry.loadSamples(samples);

    for(int i = 3; i < samples.length; i++) {
      assertTrue(samples[i] >= -1.0f && samples[i] <= 1.0f, "sample out of range at " + i + ": " + samples[i]);
    }
    assertEquals(32_767, oldField.getInt(entry));
    assertEquals(32_767, olderField.getInt(entry));
    assertEquals(32_767 / 32_768.0f, samples[4], 1e-6f);

    // Shift ranges 13..15 must decode identically to shift range 9
    final float[] expectedShift9 = decodeSingleBlock(entry, (byte)0x09, (byte)0x77);
    for(final int invalidShift : new int[] {13, 14, 15}) {
      final float[] actual = decodeSingleBlock(entry, (byte)invalidShift, (byte)0x77);
      assertArrayEquals(expectedShift9, actual, 0.0f, "shift " + invalidShift + " should match shift 9");
    }

    // Truncated / flag-0 single block must not throw OOB and must mark end=true
    final byte[] truncated = new byte[16];
    truncated[1] = 0x00;
    entry.load(truncated);
    assertDoesNotThrow(() -> entry.loadSamples(samples));
    assertTrue(entry.isEnd());
    for(int i = 3; i < samples.length; i++) {
      assertEquals(0.0f, samples[i]);
    }

    // Null data must be handled cleanly
    entry.load(null);
    assertDoesNotThrow(() -> entry.loadSamples(samples));
    assertTrue(entry.isEnd());
  }

  private static float[] decodeSingleBlock(final SoundBankEntry entry, final byte header, final byte nibbleByte) {
    final byte[] block = new byte[16];
    block[0] = header;
    block[1] = 0x07;
    for(int i = 2; i < 16; i++) {
      block[i] = nibbleByte;
    }
    final float[] samples = new float[31];
    entry.load(block);
    entry.loadSamples(samples);
    return samples;
  }

  @Test
  void reverberizerAllConfigsFitInsideWorkAreaAndBoundsCheckSetConfig() throws Exception {
    final Class<?> reverbClass = Class.forName("legend.core.audio.sequencer.Reverberizer");
    final Constructor<?> ctor = reverbClass.getDeclaredConstructor();
    ctor.setAccessible(true);
    final Object reverb = ctor.newInstance();

    final Field configsField = reverbClass.getDeclaredField("configs");
    final Field configField = reverbClass.getDeclaredField("config");
    final Field workAreaField = reverbClass.getDeclaredField("reverbWorkArea");
    configsField.setAccessible(true);
    configField.setAccessible(true);
    workAreaField.setAccessible(true);

    final Method setConfig = reverbClass.getDeclaredMethod("setConfig", int.class);
    final Method processReverb = reverbClass.getDeclaredMethod("processReverb", float.class, float.class);
    final Method getOutputLeft = reverbClass.getDeclaredMethod("getOutputLeft");
    final Method getOutputRight = reverbClass.getDeclaredMethod("getOutputRight");
    setConfig.setAccessible(true);
    processReverb.setAccessible(true);
    getOutputLeft.setAccessible(true);
    getOutputRight.setAccessible(true);

    final float[] workArea = (float[])workAreaField.get(reverb);
    assertEquals(0x2_0000, workArea.length);

    final Object[] configs = (Object[])configsField.get(null);
    assertEquals(10, configs.length);

    final Class<?> configClass = Class.forName("legend.core.audio.sequencer.Reverberizer$Config");
    final String[] offsetFields = {
      "dAPF1", "dAPF2",
      "mLSAME", "mRSAME", "mLCOMB1", "mRCOMB1", "mLCOMB2", "mRCOMB2",
      "dLSAME", "dRSAME", "mLDIFF", "mRDIFF", "mLCOMB3", "mRCOMB3",
      "mLCOMB4", "mRCOMB4", "dLDIFF", "dRDIFF", "mLAPF1", "mRAPF1", "mLAPF2", "mRAPF2"
    };

    int maxObservedOffset = 0;
    for(int i = 0; i < configs.length; i++) {
      final Object cfg = configs[i];
      for(final String fieldName : offsetFields) {
        final Field f = configClass.getDeclaredField(fieldName);
        f.setAccessible(true);
        final int offset = f.getInt(cfg);
        assertTrue(offset >= 0 && offset < workArea.length, "config " + i + " field " + fieldName + " out of range: " + offset);
        maxObservedOffset = Math.max(maxObservedOffset, offset);
      }

      setConfig.invoke(reverb, i);
      assertSame(cfg, configField.get(reverb));
      for(int s = 0; s < 32; s++) {
        processReverb.invoke(reverb, 0.25f, -0.25f);
      }
      assertTrue(Float.isFinite((float)getOutputLeft.invoke(reverb)));
      assertTrue(Float.isFinite((float)getOutputRight.invoke(reverb)));
    }

    assertTrue(maxObservedOffset > 0x8000, "expected configs 5..8 to exceed legacy 0x8000 work area");
    assertTrue(maxObservedOffset < workArea.length);

    // Invalid config IDs must be ignored without throwing or mutating active config
    final Object activeBefore = configField.get(reverb);
    assertDoesNotThrow(() -> setConfig.invoke(reverb, -1));
    assertSame(activeBefore, configField.get(reverb));
    assertDoesNotThrow(() -> setConfig.invoke(reverb, configs.length));
    assertSame(activeBefore, configField.get(reverb));
    assertDoesNotThrow(() -> setConfig.invoke(reverb, 999));
    assertSame(activeBefore, configField.get(reverb));
  }

  @Test
  void sequencerVoicePriorityStealingMaintainsZeroBasedOrderAcrossRapidNoteOns() throws Exception {
    final int voiceCount = 8;
    final Sequencer sequencer = new Sequencer(true, voiceCount, InterpolationPrecision.Retail, PitchResolution.Retail, EffectsOverTimeGranularity.Retail);

    final Field voicesField = Sequencer.class.getDeclaredField("voices");
    final Field playingVoicesField = Sequencer.class.getDeclaredField("playingVoices");
    final Method selectVoice = Sequencer.class.getDeclaredMethod("selectVoice");
    voicesField.setAccessible(true);
    playingVoicesField.setAccessible(true);
    selectVoice.setAccessible(true);

    final Class<?> voiceClass = Class.forName("legend.core.audio.sequencer.Voice");
    final Class<?> priorityClass = Class.forName("legend.core.audio.sequencer.VoicePriority");
    final Object low = enumConstant(priorityClass, "LOW");
    final Object medium = enumConstant(priorityClass, "MEDIUM");
    final Object high = enumConstant(priorityClass, "HIGH");

    final Field usedField = voiceClass.getDeclaredField("used");
    final Field priorityField = voiceClass.getDeclaredField("priority");
    final Field priorityOrderField = voiceClass.getDeclaredField("priorityOrder");
    usedField.setAccessible(true);
    priorityField.setAccessible(true);
    priorityOrderField.setAccessible(true);

    final Object[] voices = (Object[])voicesField.get(sequencer);

    // Seed pool with 2 HIGH, 3 MEDIUM, 3 LOW voices via selectVoice()
    final Object[] initialTiers = {high, medium, low, high, medium, low, medium, low};
    for(int i = 0; i < voiceCount; i++) {
      final Object voice = selectVoice.invoke(sequencer);
      assertNotNull(voice);
      final int order = playingVoicesField.getInt(sequencer) - 1;
      assertEquals(i, order);
      usedField.setBoolean(voice, true);
      priorityField.set(voice, initialTiers[i]);
      priorityOrderField.setInt(voice, order);
    }
    assertZeroBasedPermutation(voices, priorityOrderField);

    // Phase 1: 40 note-ons where LOW voices keep getting recycled -> MEDIUM and HIGH must NEVER be stolen
    for(int i = 0; i < 40; i++) {
      final int highBefore = countTier(voices, usedField, priorityField, high);
      final int medBefore = countTier(voices, usedField, priorityField, medium);
      final Object stolen = selectVoice.invoke(sequencer);
      assertNotNull(stolen);
      assertEquals(low, priorityField.get(stolen), "expected LOW voice to be stolen while LOW voices exist (step " + i + ")");

      usedField.setBoolean(stolen, true);
      priorityField.set(stolen, low);
      priorityOrderField.setInt(stolen, playingVoicesField.getInt(sequencer) - 1);

      assertEquals(highBefore, countTier(voices, usedField, priorityField, high));
      assertEquals(medBefore, countTier(voices, usedField, priorityField, medium));
      assertZeroBasedPermutation(voices, priorityOrderField);
    }

    // Phase 2: Replace stolen LOW voices with MEDIUM -> once no LOW remain, MEDIUM must be stolen and HIGH preserved
    for(int i = 0; i < 60; i++) {
      final boolean hadLow = countTier(voices, usedField, priorityField, low) > 0;
      final int highBefore = countTier(voices, usedField, priorityField, high);
      final Object stolen = selectVoice.invoke(sequencer);
      assertNotNull(stolen);
      if(hadLow) {
        assertEquals(low, priorityField.get(stolen));
      } else {
        assertEquals(medium, priorityField.get(stolen), "HIGH voice stolen while MEDIUM existed (step " + i + ")");
      }
      usedField.setBoolean(stolen, true);
      priorityField.set(stolen, medium);
      priorityOrderField.setInt(stolen, playingVoicesField.getInt(sequencer) - 1);
      assertEquals(highBefore, countTier(voices, usedField, priorityField, high));
      assertZeroBasedPermutation(voices, priorityOrderField);
    }

    // Phase 3: Upgrade remaining voices to HIGH (total 150 rapid steals) and verify oldest HIGH is stolen with intact 0..N-1 order
    for(int i = 0; i < 50; i++) {
      final boolean hadMedium = countTier(voices, usedField, priorityField, medium) > 0;
      final Object stolen = selectVoice.invoke(sequencer);
      assertNotNull(stolen);
      if(!hadMedium) {
        assertEquals(0, priorityOrderField.getInt(stolen), "expected oldest voice (order 0) when all voices share HIGH tier");
      } else {
        assertEquals(medium, priorityField.get(stolen));
      }
      usedField.setBoolean(stolen, true);
      priorityField.set(stolen, high);
      priorityOrderField.setInt(stolen, playingVoicesField.getInt(sequencer) - 1);
      assertZeroBasedPermutation(voices, priorityOrderField);
    }

    // Verify buffer count bumped >= 4
    final Field buffersField = AudioSource.class.getDeclaredField("buffers");
    buffersField.setAccessible(true);
    assertTrue(((int[])buffersField.get(sequencer)).length >= 4);
  }

  @Test
  void voiceSetModulationHonorsLayerFlagAndNullLayer() throws Exception {
    final Class<?> voiceClass = Class.forName("legend.core.audio.sequencer.Voice");
    final Class<?> lookupClass = Class.forName("legend.core.audio.sequencer.LookupTables");
    final Constructor<?> lookupCtor = lookupClass.getDeclaredConstructor(InterpolationPrecision.class, PitchResolution.class);
    lookupCtor.setAccessible(true);
    final Object lookup = lookupCtor.newInstance(InterpolationPrecision.Retail, PitchResolution.Retail);

    final Constructor<?> voiceCtor = voiceClass.getDeclaredConstructor(int.class, lookupClass);
    voiceCtor.setAccessible(true);
    final Object voice = voiceCtor.newInstance(0, lookup);

    final Field layerField = voiceClass.getDeclaredField("layer");
    final Field isModulationField = voiceClass.getDeclaredField("isModulation");
    final Field modulationField = voiceClass.getDeclaredField("modulation");
    final Method setModulation = voiceClass.getDeclaredMethod("setModulation", int.class);
    layerField.setAccessible(true);
    isModulationField.setAccessible(true);
    modulationField.setAccessible(true);
    setModulation.setAccessible(true);

    // Null layer must not enable modulation or throw
    assertDoesNotThrow(() -> setModulation.invoke(voice, 64));
    assertFalse(isModulationField.getBoolean(voice));
    assertEquals(0, modulationField.getInt(voice));

    final Class<?> soundBankClass = Class.forName("legend.core.audio.sequencer.assets.SoundBank");
    final Constructor<?> soundBankCtor = soundBankClass.getDeclaredConstructor(FileData.class);
    soundBankCtor.setAccessible(true);
    final Object soundBank = soundBankCtor.newInstance(new FileData(new byte[32]));

    final Class<?> layerClass = Class.forName("legend.core.audio.sequencer.assets.InstrumentLayer");
    final Constructor<?> layerCtor = layerClass.getDeclaredConstructor(FileData.class, soundBankClass);
    layerCtor.setAccessible(true);

    final byte[] noModBytes = new byte[16];
    noModBytes[0x0f] = 0x00;
    final Object noModLayer = layerCtor.newInstance(new FileData(noModBytes), soundBank);
    layerField.set(voice, noModLayer);
    setModulation.invoke(voice, 80);
    assertFalse(isModulationField.getBoolean(voice));
    assertEquals(0, modulationField.getInt(voice));

    final byte[] modBytes = new byte[16];
    modBytes[0x0f] = 0x20;
    final Object modLayer = layerCtor.newInstance(new FileData(modBytes), soundBank);
    layerField.set(voice, modLayer);
    setModulation.invoke(voice, 80);
    assertTrue(isModulationField.getBoolean(voice));
    assertEquals(80, modulationField.getInt(voice));
    setModulation.invoke(voice, 0);
    assertFalse(isModulationField.getBoolean(voice));
  }

  @Test
  void sequencerFadeInOutZeroTimeAndFinalVolume() throws Exception {
    final Sequencer sequencer = new Sequencer(true, 4, InterpolationPrecision.Retail, PitchResolution.Retail, EffectsOverTimeGranularity.Retail);
    final Field volL = Sequencer.class.getDeclaredField("engineVolumeLeft");
    final Field volR = Sequencer.class.getDeclaredField("engineVolumeRight");
    final Field active = AudioSource.class.getDeclaredField("active");
    final Method handleFade = Sequencer.class.getDeclaredMethod("handleFadeInOut");
    volL.setAccessible(true);
    volR.setAccessible(true);
    active.setAccessible(true);
    handleFade.setAccessible(true);

    active.setBoolean(sequencer, true);
    sequencer.fadeIn(0, 0x80);
    assertEquals(0.5f, volL.getFloat(sequencer), 1e-6f);
    assertEquals(0.5f, volR.getFloat(sequencer), 1e-6f);

    sequencer.fadeOut(0);
    assertEquals(0.0f, volL.getFloat(sequencer), 1e-6f);
    assertEquals(0.0f, volR.getFloat(sequencer), 1e-6f);

    sequencer.fadeIn(2, 0x80);
    handleFade.invoke(sequencer);
    handleFade.invoke(sequencer);
    handleFade.invoke(sequencer);
    assertEquals(0.5f, volL.getFloat(sequencer), 1e-6f);
    assertEquals(0.5f, volR.getFloat(sequencer), 1e-6f);

    sequencer.fadeOut(2);
    handleFade.invoke(sequencer);
    handleFade.invoke(sequencer);
    handleFade.invoke(sequencer);
    assertEquals(0.0f, volL.getFloat(sequencer), 1e-6f);
    assertEquals(0.0f, volR.getFloat(sequencer), 1e-6f);
  }

  @Test
  void musicOverrideSourceDiscoveryMetadataParsingAndFallback() throws Exception {
    // Missing mods root or absent song returns null cleanly (fallback to PSX sequencer)
    assertNull(MusicOverrideSource.findOverride(this.tempDir.resolve("missing"), 12));
    assertNull(MusicOverrideSource.createForSong(this.tempDir, 12));
    assertNull(MusicOverrideSource.findOverride(this.tempDir, -1));

    // Loop tag parsing variants
    assertEquals(new LoopPoints(48_000L, 144_000L), MusicOverrideSource.parseLoopTags("LOOPSTART=48000", "LOOPEND=144000"));
    assertEquals(new LoopPoints(10_000L, 50_000L), MusicOverrideSource.parseLoopTags("loop_start=10000", "LOOPLENGTH=40000"));
    assertEquals(new LoopPoints(22_050L, -1L), MusicOverrideSource.parseLoopTags(Map.of("loopstart", "22050")));
    assertEquals(new LoopPoints(0L, 88_200L), MusicOverrideSource.parseLoopTags(Map.of("LOOP_END", "88200")));
    assertEquals(LoopPoints.NONE, MusicOverrideSource.parseLoopTags("LOOPSTART=5000", "LOOPEND=5000"));
    assertEquals(LoopPoints.NONE, MusicOverrideSource.parseLoopTags("LOOPSTART=5000", "LOOPEND=1000"));
    assertEquals(LoopPoints.NONE, MusicOverrideSource.parseLoopTags("LOOPSTART=-10", "LOOPEND=bad"));

    // Extension precedence (.opus > .ogg > .flac) and mod directory precedence (lexicographical)
    final Path modA = this.tempDir.resolve("a_mod/music");
    final Path modB = this.tempDir.resolve("b_mod/music");
    Files.createDirectories(modA);
    Files.createDirectories(modB);

    final Path flacFile = modA.resolve("42.flac");
    Files.write(flacFile, buildSyntheticFlac("LOOPSTART=1234", "LOOPEND=5678"));
    final Path oggOpusFile = modB.resolve("42.opus");
    Files.write(oggOpusFile, buildSyntheticOggOpus("LOOPSTART=9000", "LOOPEND=18000"));

    assertEquals(flacFile, MusicOverrideSource.findOverride(this.tempDir, 42));
    final MusicOverrideSource flacSource = MusicOverrideSource.createForSong(this.tempDir, 42);
    assertNotNull(flacSource);
    assertEquals(new LoopPoints(1234L, 5678L), flacSource.getLoopPoints());

    final Path opusInModA = modA.resolve("42.opus");
    Files.write(opusInModA, buildSyntheticOggOpus("LOOPSTART=9000", "LOOPEND=18000"));
    assertEquals(opusInModA, MusicOverrideSource.findOverride(this.tempDir, 42));
    final MusicOverrideSource opusSource = MusicOverrideSource.createForSong(this.tempDir, 42);
    assertNotNull(opusSource);
    assertEquals(new LoopPoints(9000L, 18_000L), opusSource.getLoopPoints());

    // Ogg Vorbis comment header parsing
    final Path vorbisFile = modA.resolve("7.ogg");
    Files.write(vorbisFile, buildSyntheticOggVorbis("loopstart=2048", "looplength=4096"));
    assertEquals(new LoopPoints(2048L, 6144L), MusicOverrideSource.readLoopPoints(vorbisFile));

    // Volume & fade hooks (zero-tick + multi-tick) and gain clamping
    opusSource.setPlayerVolume(0.5f);
    opusSource.fadeIn(0, 0x80);
    assertEquals(0.25f, opusSource.getEffectiveVolumeLeft(), 1e-6f);
    assertEquals(0.25f, opusSource.getEffectiveVolumeRight(), 1e-6f);
    opusSource.fadeOut(0);
    assertEquals(0.0f, opusSource.getEffectiveVolumeLeft(), 1e-6f);

    opusSource.fadeIn(2, 0x80);
    opusSource.updateFade();
    opusSource.updateFade();
    opusSource.updateFade();
    assertEquals(0.25f, opusSource.getEffectiveVolumeLeft(), 1e-6f);

    final short[] pcm = {30_000, -30_000};
    MusicOverrideSource.applyGain(pcm, 1, 2, 2.0f, 2.0f);
    assertEquals(Short.MAX_VALUE, pcm[0]);
    assertEquals(Short.MIN_VALUE, pcm[1]);
  }

  private MusicOverrideSource override() {
    return new MusicOverrideSource(1, this.tempDir.resolve("1.ogg"), LoopPoints.NONE);
  }

  private static void setPlaying(final MusicOverrideSource source) throws ReflectiveOperationException {
    final Field paused = MusicOverrideSource.class.getDeclaredField("paused");
    paused.setAccessible(true);
    paused.setBoolean(source, false);
  }

  @Test
  void musicOverrideFollowsSequenceVolume() throws Exception {
    final MusicOverrideSource source = this.override();
    setPlaying(source);

    // Songs are set to 40 when they're loaded, that has to be the track's own volume
    assertEquals(1.0f, source.getEffectiveVolumeLeft(), 1e-6f);
    assertEquals(40, source.setSequenceVolume(40));
    assertEquals(1.0f, source.getEffectiveVolumeLeft(), 1e-6f);

    // Louder doesn't clip, but is still reported to scripts
    source.setSequenceVolume(127);
    assertEquals(127, source.getSequenceVolume());
    assertEquals(1.0f, source.getEffectiveVolumeRight(), 1e-6f);

    // Independent of the other volumes
    source.setSequenceVolume(20);
    source.setPlayerVolume(0.5f);
    source.fadeIn(0, 0x80);
    assertEquals(0.125f, source.getEffectiveVolumeLeft(), 1e-6f);
    source.setMainVolume(0x80, 0x80);
    assertEquals(0.25f, source.getEffectiveVolumeLeft(), 1e-6f);
    assertEquals(20, source.getSequenceVolume());

    assertEquals(20, source.setSequenceVolume(0));
    assertEquals(0.0f, source.getEffectiveVolumeLeft(), 1e-6f);
  }

  @Test
  void musicOverrideChangesSequenceVolumeOverTime() throws Exception {
    final MusicOverrideSource source = this.override();
    setPlaying(source);

    // Same steps as the sequencer: one tick at the old volume, done one tick after the time has passed
    assertEquals(40, source.changeSequenceVolumeOverTime(0, 4));
    assertEquals(0x4, source.getSequenceVolumeOverTimeFlags());
    for(final int expected : new int[] {40, 30, 20, 10}) {
      source.updateSequenceVolume();
      assertEquals(expected, source.getSequenceVolume());
      assertEquals(0x4, source.getSequenceVolumeOverTimeFlags());
    }
    source.updateSequenceVolume();
    assertEquals(0, source.getSequenceVolume());
    assertEquals(0, source.getSequenceVolumeOverTimeFlags());

    source.changeSequenceVolumeOverTime(40, 4);
    assertEquals(0x8, source.getSequenceVolumeOverTimeFlags());

    // Setting the volume while playing cancels the change
    source.setSequenceVolume(10);
    assertEquals(0, source.getSequenceVolumeOverTimeFlags());
    source.updateSequenceVolume();
    assertEquals(10, source.getSequenceVolume());

    // No time applies immediately, and an unfinished change can be completed
    assertEquals(10, source.changeSequenceVolumeOverTime(30, 0));
    assertEquals(30, source.getSequenceVolume());
    assertEquals(0, source.getSequenceVolumeOverTimeFlags());
    source.changeSequenceVolumeOverTime(5, 100);
    source.finishSequenceVolumeChange();
    assertEquals(5, source.getSequenceVolume());
    assertEquals(0, source.getSequenceVolumeOverTimeFlags());
  }

  @Test
  void pausedMusicOverrideFadesInFromZeroAndKeepsTime() {
    final MusicOverrideSource source = this.override();

    // Audio#startSequenceAndChangeVolumeOverTime starts the change, then sets the volume to 0
    source.changeSequenceVolumeOverTime(40, 4);
    source.setSequenceVolume(0);
    assertEquals(0x8, source.getSequenceVolumeOverTimeFlags());
    source.updateSequenceVolume();
    assertEquals(0, source.getSequenceVolume());
    source.updateSequenceVolume();
    assertEquals(10, source.getSequenceVolume());

    // The change finishes on time even if the song is never started
    final long now = System.nanoTime();
    source.updateSequenceVolumeWhilePaused(now - 1_000_000_000L);
    assertEquals(0x8, source.getSequenceVolumeOverTimeFlags());
    source.updateSequenceVolumeWhilePaused(now + 1_000_000_000L);
    assertEquals(40, source.getSequenceVolume());
    assertEquals(0, source.getSequenceVolumeOverTimeFlags());
  }

  private static Object enumConstant(final Class<?> enumClass, final String name) {
    for(final Object constant : enumClass.getEnumConstants()) {
      if(((Enum<?>)constant).name().equals(name)) {
        return constant;
      }
    }
    throw new IllegalArgumentException("Missing enum constant " + name + " in " + enumClass.getName());
  }

  private static void assertZeroBasedPermutation(final Object[] voices, final Field priorityOrderField) throws IllegalAccessException {
    final BitSet seen = new BitSet(voices.length);
    for(final Object voice : voices) {
      final int order = priorityOrderField.getInt(voice);
      assertTrue(order >= 0 && order < voices.length, "priorityOrder out of 0..N-1 range: " + order);
      assertFalse(seen.get(order), "duplicate priorityOrder: " + order);
      seen.set(order);
    }
    assertEquals(voices.length, seen.cardinality());
  }

  private static int countTier(final Object[] voices, final Field usedField, final Field priorityField, final Object tier) throws IllegalAccessException {
    int count = 0;
    for(final Object voice : voices) {
      if(usedField.getBoolean(voice) && priorityField.get(voice) == tier) {
        count++;
      }
    }
    return count;
  }

  private static byte[] buildSyntheticFlac(final String... comments) {
    final byte[] commentBlock = buildVorbisCommentPayload(comments);
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.writeBytes("fLaC".getBytes(StandardCharsets.US_ASCII));
    out.write(0x84); // isLast=1, blockType=4 (VORBIS_COMMENT)
    out.write((commentBlock.length >>> 16) & 0xff);
    out.write((commentBlock.length >>> 8) & 0xff);
    out.write(commentBlock.length & 0xff);
    out.writeBytes(commentBlock);
    return out.toByteArray();
  }

  private static byte[] buildSyntheticOggOpus(final String... comments) {
    final byte[] head = "OpusHead".getBytes(StandardCharsets.US_ASCII);
    final ByteArrayOutputStream tags = new ByteArrayOutputStream();
    tags.writeBytes("OpusTags".getBytes(StandardCharsets.US_ASCII));
    tags.writeBytes(buildVorbisCommentPayload(comments));
    return buildTwoPacketOgg(head, tags.toByteArray());
  }

  private static byte[] buildSyntheticOggVorbis(final String... comments) {
    final byte[] idHeader = {0x01, 'v', 'o', 'r', 'b', 'i', 's'};
    final ByteArrayOutputStream commentHeader = new ByteArrayOutputStream();
    commentHeader.writeBytes(new byte[] {0x03, 'v', 'o', 'r', 'b', 'i', 's'});
    commentHeader.writeBytes(buildVorbisCommentPayload(comments));
    return buildTwoPacketOgg(idHeader, commentHeader.toByteArray());
  }

  private static byte[] buildTwoPacketOgg(final byte[] packet0, final byte[] packet1) {
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    writeOggPage(out, (byte)0x02, 0, packet0);
    writeOggPage(out, (byte)0x00, 1, packet1);
    return out.toByteArray();
  }

  private static void writeOggPage(final ByteArrayOutputStream out, final byte headerType, final int sequence, final byte[] packet) {
    out.writeBytes("OggS".getBytes(StandardCharsets.US_ASCII));
    out.write(0); // version
    out.write(headerType);
    out.writeBytes(new byte[8]); // granule pos
    out.writeBytes(new byte[4]); // serial
    writeIntLe(out, sequence);
    out.writeBytes(new byte[4]); // crc (not validated by comment reader)
    final int fullSegments = packet.length / 255;
    final int tail = packet.length % 255;
    out.write(fullSegments + 1);
    for(int i = 0; i < fullSegments; i++) {
      out.write(255);
    }
    out.write(tail);
    out.writeBytes(packet);
  }

  private static byte[] buildVorbisCommentPayload(final String... comments) {
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    final byte[] vendor = "test".getBytes(StandardCharsets.UTF_8);
    writeIntLe(out, vendor.length);
    out.writeBytes(vendor);
    writeIntLe(out, comments.length);
    for(final String comment : comments) {
      final byte[] bytes = comment.getBytes(StandardCharsets.UTF_8);
      writeIntLe(out, bytes.length);
      out.writeBytes(bytes);
    }
    return out.toByteArray();
  }

  private static void writeIntLe(final ByteArrayOutputStream out, final int value) {
    out.write(value & 0xff);
    out.write((value >>> 8) & 0xff);
    out.write((value >>> 16) & 0xff);
    out.write((value >>> 24) & 0xff);
  }

  @Test
  void xaAdpcmAndVoiceUseTwelveMinusRangeShift() {
    // Shift range 12 -> left-shift = 12 - 12 = 0 (nibble +1 => sample +1, NOT +4096)
    final byte[] sector = new byte[2352];
    sector[24 + 4] = 0x0C; // filter 0, range 12 for blk 0 nibble 0
    sector[24 + 16] = 0x01; // sample 0 nibble 0 = +1
    final short[] decoded = new legend.core.spu.XaAdpcm().decodeSector(sector, (byte)0x01);
    assertEquals((short)1, decoded[0], "XaAdpcm range 12 must produce left-shift 0");

    // Shift range 0 -> left-shift = 12 - 0 = 12 (nibble +1 => sample +4096)
    sector[24 + 4] = 0x00;
    final short[] decodedLoud = new legend.core.spu.XaAdpcm().decodeSector(sector, (byte)0x01);
    assertEquals((short)4096, decodedLoud[0], "XaAdpcm range 0 must produce left-shift 12");

    // SPU Voice: shift range 12 -> left-shift = 0 (nibble +1 => sample +1)
    final legend.core.spu.Voice voice = new legend.core.spu.Voice(0);
    final byte[] block = new byte[16];
    block[0] = 0x0C; // filter 0, range 12
    block[2] = 0x01; // first sample nibble = +1
    voice.data = new FileData(block);
    voice.currentAddress = 0;
    voice.decodeSamples();
    assertEquals((short)1, voice.decodedSamples[0], "Voice range 12 must produce left-shift 0");

    block[0] = 0x00; // filter 0, range 0
    voice.old = 0;
    voice.older = 0;
    voice.decodeSamples();
    assertEquals((short)4096, voice.decodedSamples[0], "Voice range 0 must produce left-shift 12");
  }
}
