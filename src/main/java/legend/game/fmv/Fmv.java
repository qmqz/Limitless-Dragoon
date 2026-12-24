package legend.game.fmv;

import legend.core.Config;
import legend.core.MathHelper;
import legend.core.audio.GenericSource;
import legend.core.gpu.Bpp;
import legend.core.platform.WindowEvents;
import legend.core.platform.input.ButtonInputActivation;
import legend.core.platform.input.InputActivation;
import legend.core.platform.input.InputBindings;
import legend.core.platform.input.InputButton;
import legend.core.platform.input.InputClass;
import legend.core.platform.input.InputKey;
import legend.core.platform.input.KeyInputActivation;
import legend.core.platform.input.ScancodeInputActivation;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.WidescreenMode;
import legend.core.spu.XaAdpcm;
import legend.game.EngineStateType;
import legend.game.i18n.DiscLanguage;
import legend.game.i18n.I18n;
import legend.game.modding.coremod.CoreMod;
import legend.game.unpacker.FileData;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Vector2i;
import org.joml.Vector3i;

import javax.annotation.Nullable;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.legendofdragoon.modloader.ModContainer;

import static legend.core.GameEngine.AUDIO_THREAD;
import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.DISCORD;
import static legend.core.GameEngine.MODS;
import static legend.core.GameEngine.PLATFORM;
import static legend.core.GameEngine.RENDERER;
import static legend.game.EngineStates.engineStateOnceLoaded_8004dd24;
import static legend.game.Graphics.clearBlue_800babc0;
import static legend.game.Graphics.clearGreen_800bb104;
import static legend.game.Graphics.clearRed_8007a3a8;
import static legend.game.Rumble.adjustRumbleOverTime;
import static legend.game.Rumble.startRumbleIntensity;
import static legend.game.Rumble.stopRumble;
import static legend.game.SItem.UI_WHITE;
import static legend.game.Scus94491BpeSegment_800b.submapId_800bd808;
import static legend.game.Text.renderText;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FMV_SKIP;
import static legend.game.sound.Audio.sssqResetStuff;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;

public final class Fmv {
  private Fmv() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(Fmv.class);

  private static final String[] diskFmvs_80052d7c = {
    "STR/DEMOH.IKI", "STR/DEMO2.IKI", "STR/OPENH.IKI", "STR/WAR1H.IKI",
    "STR/TVRH.IKI", "STR/GOAST.IKI", "STR/ROZEH.IKI",
    "STR/TREEH.IKI", "STR/WAR2H.IKI", "STR/BLACKH.IKI", "STR/DRAGON1.IKI", "STR/DENIN.IKI", "STR/DENIN2.IKI", "STR/DRAGON2.IKI", "STR/DEIASH.IKI",
    "STR/MOONH.IKI", "STR/ENDING1H.IKI", "STR/ENDING2H.IKI",
  };

  private static final ZeroRunLengthAc ESCAPE_CODE = new ZeroRunLengthAc(BitStreamCode._000001___________, true, false);
  private static final ZeroRunLengthAc END_OF_BLOCK = new ZeroRunLengthAc(BitStreamCode._10_______________, MdecCode.MDEC_END_OF_DATA_TOP6, MdecCode.MDEC_END_OF_DATA_BOTTOM10, false, true);

  private static final ZeroRunLengthAcLookup AC_VARIABLE_LENGTH_CODES_MPEG1 = new ZeroRunLengthAcLookup.Builder()
    //  Code        "Run" "Level"
    ._11s              (0 ,  1)
    ._011s             (1 ,  1)
    ._0100s            (0 ,  2)
    ._0101s            (2 ,  1)
    ._00101s           (0 ,  3)
    ._00110s           (4 ,  1)
    ._00111s           (3 ,  1)
    ._000100s          (7 ,  1)
    ._000101s          (6 ,  1)
    ._000110s          (1 ,  2)
    ._000111s          (5 ,  1)
    ._0000100s         (2 ,  2)
    ._0000101s         (9 ,  1)
    ._0000110s         (0 ,  4)
    ._0000111s         (8 ,  1)
    ._00100000s        (13,  1)
    ._00100001s        (0 ,  6)
    ._00100010s        (12,  1)
    ._00100011s        (11,  1)
    ._00100100s        (3 ,  2)
    ._00100101s        (1 ,  3)
    ._00100110s        (0 ,  5)
    ._00100111s        (10,  1)
    ._0000001000s      (16,  1)
    ._0000001001s      (5 ,  2)
    ._0000001010s      (0 ,  7)
    ._0000001011s      (2 ,  3)
    ._0000001100s      (1 ,  4)
    ._0000001101s      (15,  1)
    ._0000001110s      (14,  1)
    ._0000001111s      (4 ,  2)
    ._000000010000s    (0 , 11)
    ._000000010001s    (8 ,  2)
    ._000000010010s    (4 ,  3)
    ._000000010011s    (0 , 10)
    ._000000010100s    (2 ,  4)
    ._000000010101s    (7 ,  2)
    ._000000010110s    (21,  1)
    ._000000010111s    (20,  1)
    ._000000011000s    (0 ,  9)
    ._000000011001s    (19,  1)
    ._000000011010s    (18,  1)
    ._000000011011s    (1 ,  5)
    ._000000011100s    (3 ,  3)
    ._000000011101s    (0 ,  8)
    ._000000011110s    (6 ,  2)
    ._000000011111s    (17,  1)
    ._0000000010000s   (10,  2)
    ._0000000010001s   (9 ,  2)
    ._0000000010010s   (5 ,  3)
    ._0000000010011s   (3 ,  4)
    ._0000000010100s   (2 ,  5)
    ._0000000010101s   (1 ,  7)
    ._0000000010110s   (1 ,  6)
    ._0000000010111s   (0 , 15)
    ._0000000011000s   (0 , 14)
    ._0000000011001s   (0 , 13)
    ._0000000011010s   (0 , 12)
    ._0000000011011s   (26,  1)
    ._0000000011100s   (25,  1)
    ._0000000011101s   (24,  1)
    ._0000000011110s   (23,  1)
    ._0000000011111s   (22,  1)
    ._00000000010000s  (0 , 31)
    ._00000000010001s  (0 , 30)
    ._00000000010010s  (0 , 29)
    ._00000000010011s  (0 , 28)
    ._00000000010100s  (0 , 27)
    ._00000000010101s  (0 , 26)
    ._00000000010110s  (0 , 25)
    ._00000000010111s  (0 , 24)
    ._00000000011000s  (0 , 23)
    ._00000000011001s  (0 , 22)
    ._00000000011010s  (0 , 21)
    ._00000000011011s  (0 , 20)
    ._00000000011100s  (0 , 19)
    ._00000000011101s  (0 , 18)
    ._00000000011110s  (0 , 17)
    ._00000000011111s  (0 , 16)
    ._000000000010000s (0 , 40)
    ._000000000010001s (0 , 39)
    ._000000000010010s (0 , 38)
    ._000000000010011s (0 , 37)
    ._000000000010100s (0 , 36)
    ._000000000010101s (0 , 35)
    ._000000000010110s (0 , 34)
    ._000000000010111s (0 , 33)
    ._000000000011000s (0 , 32)
    ._000000000011001s (1 , 14)
    ._000000000011010s (1 , 13)
    ._000000000011011s (1 , 12)
    ._000000000011100s (1 , 11)
    ._000000000011101s (1 , 10)
    ._000000000011110s (1 ,  9)
    ._000000000011111s (1 ,  8)
    ._0000000000010000s(1 , 18)
    ._0000000000010001s(1 , 17)
    ._0000000000010010s(1 , 16)
    ._0000000000010011s(1 , 15)
    ._0000000000010100s(6 ,  3)
    ._0000000000010101s(16,  2)
    ._0000000000010110s(15,  2)
    ._0000000000010111s(14,  2)
    ._0000000000011000s(13,  2)
    ._0000000000011001s(12,  2)
    ._0000000000011010s(11,  2)
    ._0000000000011011s(31,  1)
    ._0000000000011100s(30,  1)
    ._0000000000011101s(29,  1)
    ._0000000000011110s(28,  1)
    ._0000000000011111s(27,  1)
    .add(ESCAPE_CODE)
    .add(END_OF_BLOCK)
    .build();

  private static final int[] reverseZigzag = {
     0,  1,  8, 16,  9,  2,  3, 10,
    17, 24, 32, 25, 18, 11,  4,  5,
    12, 19, 26, 33, 40, 48, 41, 34,
    27, 20, 13,  6,  7, 14, 21, 28,
    35, 42, 49, 56, 57, 50, 43, 36,
    29, 22, 15, 23, 30, 37, 44, 51,
    58, 59, 52, 45, 38, 31, 39, 46,
    53, 60, 61, 54, 47, 55, 62, 63,
  };

  private static final int[] quantizationMatrix = {
     2, 16, 19, 22, 26, 27, 29, 34,
    16, 16, 22, 24, 27, 29, 34, 37,
    19, 22, 26, 27, 29, 34, 34, 38,
    22, 22, 26, 27, 29, 34, 37, 40,
    22, 26, 27, 29, 32, 35, 40, 48,
    26, 27, 29, 32, 35, 40, 48, 58,
    26, 27, 29, 34, 38, 46, 56, 69,
    27, 29, 35, 38, 46, 56, 69, 83,
  };

  private static final int[] PSX_DEFAULT_COSINE_MATRIX = {
    23170,  23170,  23170,  23170,  23170,  23170,  23170,  23170,
    32138,  27245,  18204,   6392,  -6393, -18205, -27246, -32139,
    30273,  12539, -12540, -30274, -30274, -12540,  12539,  30273,
    27245,  -6393, -32139, -18205,  18204,  32138,   6392, -27246,
    23170, -23171, -23171,  23170,  23170, -23171, -23171,  23170,
    18204, -32139,   6392,  27245, -27246,  -6393,  32138, -18205,
    12539, -30274,  30273, -12540, -12540,  30273, -30274,  12539,
     6392, -18205,  27245, -32139,  32138, -27246,  18204,  -6393,
  };

  private static final String[] HD_FMV_EXTENSIONS = { ".mp4", ".mkv", ".webm" };
  private static final Path MODS_DIR = Path.of("mods");
  private static final int RETAIL_SKIP_TEXT_FRAMES = 60;
  private static final int EUROPEAN_SKIP_TEXT_FRAMES = 100;
  private static final int HD_SKIP_TEXT_FRAMES = 240;
  private static final int EUROPEAN_SECTORS_PER_FRAME = 12;
  private static final int VIDEO_SECTOR_MAGIC = 0x8001_0160;
  private static final int MAX_RETAIL_FMV_DIM = 1024;

  private static Runnable oldRenderer;
  private static WidescreenMode oldWidescreenMode;
  private static int oldFps;
  private static int sector;
  private static int frame;

  private static float volume = 1.0f;
  private static GenericSource source;
  private static XaAdpcm xaAdpcm;

  private static WindowEvents.KeyPressed keyPress;
  private static WindowEvents.ButtonPressed buttonPressed;
  private static WindowEvents.InputActionPressed inputActionPressed;
  private static WindowEvents.Click click;
  private static volatile boolean shouldStop;
  private static boolean stopping;
  private static boolean playingHd;
  private static boolean repeatFrame;
  private static float displayHeight;

  private static Obj texturedObj;
  private static Texture displayTexture;
  private static final Vector2i oldProjectionSize = new Vector2i();
  private static final Vector3i oldClearColour = new Vector3i();
  private static final Matrix4f transforms = new Matrix4f();

  private static RumbleData[] rumbleData;
  private static int rumbleFrames;
  private static int lastHdRumbleFrame = -1;

  private static InputClass currentInputSource;
  private static int skipTextFramesRemained;
  private static int skipTextDurationFrames = RETAIL_SKIP_TEXT_FRAMES;
  private static String skipText;
  private static InputButton skipButton;
  private static InputKey skipKey;
  private static InputKey skipScancode;
  private static boolean isKeyboardInput;
  private static boolean isControllerInput;

  // Reusable retail decode scratch buffers (cleared on stop)
  private static final int[] coefficientsScratch = new int[64];
  private static final VariableLengthCode vlcScratch = new VariableLengthCode();
  private static final PsxYCbCr_int yccScratch = new PsxYCbCr_int();
  private static final RGB rgb1Scratch = new RGB(), rgb2Scratch = new RGB(), rgb3Scratch = new RGB(), rgb4Scratch = new RGB();
  private static int cachedBlockW = -1;
  private static int cachedBlockH = -1;
  private static int cachedFrameW = -1;
  private static int cachedFrameH = -1;
  private static byte[] initialBlockCodesScratch;
  private static int[] chromaMacroBlockOffsetLookup;
  private static int[] lumaBlockOffsetLookup;
  private static int[] crScratch;
  private static int[] cbScratch;
  private static int[] lumaScratch;
  private static int[] framePixelsScratch;

  public static boolean isPlaying;

  public static void playCurrentFmv(final int fmvIndex, final EngineStateType<?> afterFmvState) {
    sssqResetStuff();

    submapId_800bd808 = -1;

    if(fmvIndex < 0 || fmvIndex >= diskFmvs_80052d7c.length) {
      LOGGER.warn("Invalid FMV index %d", fmvIndex);
      isPlaying = false;
      engineStateOnceLoaded_8004dd24 = afterFmvState;
      return;
    }

    rumbleData = RumbleData.load(Loader.loadFileSync("SECT/DRGN0.BIN/5721/" + fmvIndex));
    rumbleFrames = 0;

    final String retailFile = diskFmvs_80052d7c[fmvIndex];
    isPlaying = true;

    // HD movies only have English voices
    final Path hdVideo = DiscLanguage.hasVoiceFile(retailFile) ? null : findHdFmv(retailFile);
    if(hdVideo != null) {
      try {
        playHd(hdVideo);
        engineStateOnceLoaded_8004dd24 = afterFmvState;
        return;
      } catch(final Exception | LinkageError e) {
        LOGGER.warn("Failed to play HD FMV %s, falling back to retail %s", hdVideo, retailFile, e);
        cleanupHdState();
      }
    }

    Fmv.play(retailFile, true);
    engineStateOnceLoaded_8004dd24 = afterFmvState;
  }

  @Nullable
  private static Path findHdFmv(final String retailPath) {
    final int slash = Math.max(retailPath.lastIndexOf('/'), retailPath.lastIndexOf('\\'));
    final String fileName = slash >= 0 ? retailPath.substring(slash + 1) : retailPath;
    final int dot = fileName.lastIndexOf('.');
    final String baseName = dot >= 0 ? fileName.substring(0, dot) : fileName;
    if(baseName.isEmpty()) {
      return null;
    }

    final Set<String> candidateNames = new LinkedHashSet<>();
    candidateNames.add(baseName);
    candidateNames.add(baseName.toLowerCase(Locale.ROOT));

    final Set<Path> modRoots = new LinkedHashSet<>();
    for(final ModContainer mod : MODS.getLoadedMods()) {
      if(mod.modId != null && !mod.modId.isBlank()) {
        modRoots.add(MODS_DIR.resolve(mod.modId));
      }
    }

    if(Files.isDirectory(MODS_DIR)) {
      final Set<String> allModIds = MODS.getAllModIds();
      final List<Path> discoveredDirs = new ArrayList<>();
      try(final DirectoryStream<Path> stream = Files.newDirectoryStream(MODS_DIR)) {
        for(final Path entry : stream) {
          if(!Files.isDirectory(entry)) {
            continue;
          }
          final String dirName = entry.getFileName().toString();
          if(allModIds.contains(dirName) && !MODS.isLoaded(dirName)) {
            continue;
          }
          discoveredDirs.add(entry);
        }
      } catch(final Exception e) {
        LOGGER.warn("Failed to scan mods directory for HD FMVs", e);
      }
      Collections.sort(discoveredDirs);
      modRoots.addAll(discoveredDirs);
    }

    for(final Path modRoot : modRoots) {
      final Path fmvDir = modRoot.resolve("fmv");
      if(!Files.isDirectory(fmvDir)) {
        continue;
      }

      for(final String candidateName : candidateNames) {
        for(final String ext : HD_FMV_EXTENSIONS) {
          final Path candidate = fmvDir.resolve(candidateName + ext);
          if(Files.isRegularFile(candidate)) {
            return candidate;
          }
        }
      }
    }

    return null;
  }

  private static void playHd(final Path hdVideo) throws Exception {
    LOGGER.info("Playing HD FMV override %s", hdVideo);

    shouldStop = false;
    stopping = false;
    playingHd = true;
    skipText = null;
    currentInputSource = null;
    skipTextFramesRemained = 0;
    skipTextDurationFrames = HD_SKIP_TEXT_FRAMES;
    isKeyboardInput = false;
    isControllerInput = false;
    rumbleFrames = 0;
    lastHdRumbleFrame = -1;

    registerSkipListeners();

    try {
      VideoPlayer.play(hdVideo, () -> {
        if(shouldStop) {
          VideoPlayer.requestStop();
          return;
        }

        final int audioFmvFrame = Math.max(0, (int)(VideoPlayer.getPlaybackTimeSeconds() * 15.0));
        if(audioFmvFrame > lastHdRumbleFrame) {
          for(int f = lastHdRumbleFrame + 1; f <= audioFmvFrame; f++) {
            tickRumble(f);
          }
          lastHdRumbleFrame = audioFmvFrame;
        }

        handleSkipText();
        displaySkipText();
      }, Fmv::cleanupHdState, false);
    } catch(final Exception e) {
      cleanupHdState();
      throw e;
    }
  }

  private static void cleanupHdState() {
    removeSkipListeners();
    stopRumble(0);
    rumbleData = null;
    rumbleFrames = 0;
    lastHdRumbleFrame = -1;
    skipText = null;
    currentInputSource = null;
    skipTextFramesRemained = 0;
    skipTextDurationFrames = RETAIL_SKIP_TEXT_FRAMES;
    isKeyboardInput = false;
    isControllerInput = false;
    shouldStop = false;
    stopping = false;
    playingHd = false;
    isPlaying = false;
    xaAdpcm = null;
  }

  private static void registerSkipListeners() {
    removeSkipListeners();

    skipButton = null;
    skipKey = null;
    skipScancode = null;

    final List<InputActivation> activations = InputBindings.getActivationsForAction(INPUT_ACTION_FMV_SKIP.get());

    for(final InputActivation activation : activations) {
      if(activation instanceof final ButtonInputActivation button) {
        skipButton = button.button;
      } else if(activation instanceof final KeyInputActivation key) {
        skipKey = key.key;
      } else if(activation instanceof final ScancodeInputActivation key) {
        skipScancode = key.key;
      }
    }

    keyPress = RENDERER.events().onKeyPress((window, key, scancode, mods, repeat) -> {
      if(!isControllerInput && !shouldStop && !repeat) {
        isKeyboardInput = true;
      }
    });

    buttonPressed = RENDERER.events().onButtonPress((window, action, repeat) -> {
      if(!isKeyboardInput && !shouldStop && !repeat) {
        isControllerInput = true;
      }
    });

    inputActionPressed = RENDERER.events().onInputActionPressed((window, action, repeat) -> {
      if(action == INPUT_ACTION_FMV_SKIP.get()) {
        if(isValidSkipInput(window.getInputClass()) && !repeat) {
          shouldStop = true;
        } else {
          handleSkipText();
        }
      }
    });

    click = RENDERER.events().onMouseRelease((window, x, y, button, mods) -> {
      if(isValidSkipInput(InputClass.MOUSE)) {
        shouldStop = true;
      } else {
        setSkipText(I18n.translate("lod_core.config.fmv.skip_mouse"), InputClass.MOUSE);
      }
    });
  }

  private static void removeSkipListeners() {
    if(inputActionPressed != null) {
      RENDERER.events().removeInputActionPressed(inputActionPressed);
      inputActionPressed = null;
    }

    if(keyPress != null) {
      RENDERER.events().removeKeyPress(keyPress);
      keyPress = null;
    }

    if(click != null) {
      RENDERER.events().removeMouseRelease(click);
      click = null;
    }

    if(buttonPressed != null) {
      RENDERER.events().removeButtonPress(buttonPressed);
      buttonPressed = null;
    }
  }

  private static void tickRumble(final int fmvFrame) {
    if(rumbleData != null) {
      for(final RumbleData rumble : rumbleData) {
        if(rumble.frame == fmvFrame) {
          startRumbleIntensity(0, rumble.initialIntensity);
          adjustRumbleOverTime(0, rumble.endingIntensity, rumble.duration, 1);
          rumbleFrames = rumble.duration;
        }
      }

      if(rumbleFrames > 0) {
        rumbleFrames--;
        if(rumbleFrames == 0) {
          stopRumble(0);
        }
      }
    }
  }

  private static void displaySkipText() {
    if(skipText != null) {
      renderText(skipText, 10.0f, 10.0f, UI_WHITE);
    }
  }

  private static void setSkipText(final String text, final InputClass inputSource) {
    skipText = text;
    currentInputSource = inputSource;
    skipTextFramesRemained = skipTextDurationFrames;
  }

  private static void handleSkipText() {
    if(isKeyboardInput) {
      if(skipKey != null) {
        setSkipText(I18n.translate("lod_core.config.fmv.skip_keyboard", PLATFORM.getKeyName(skipKey)), InputClass.KEYBOARD);
      } else if(skipScancode != null) {
        setSkipText(I18n.translate("lod_core.config.fmv.skip_keyboard", PLATFORM.getScancodeName(skipScancode)), InputClass.KEYBOARD);
      }

      isKeyboardInput = false;
    } else if(isControllerInput) {
      if(skipButton != null) {
        setSkipText(I18n.translate("lod_core.config.fmv.skip_controller", skipButton.codepoint), InputClass.GAMEPAD);
      }
      isControllerInput = false;
    }

    if(skipTextFramesRemained > 0) {
      skipTextFramesRemained--;
      if(skipTextFramesRemained == 0) {
        skipText = null;
        currentInputSource = null;
      }
    }
  }

  private static boolean isValidSkipInput(final InputClass source) {
    return skipText != null && currentInputSource == source;
  }

  private static void play(final String file, final boolean doubleSpeed) {
    LOGGER.info("Playing FMV %s", file);

    shouldStop = false;
    stopping = false;
    playingHd = false;

    final byte[] data = new byte[2352];
    final SectorHeader header = new SectorHeader(data);
    final VideoSector video = new VideoSector(data);

    final FileData fileData = Loader.loadFileSync(file);

    // (150|75) sectors per second / 15 frames per second. Movies of European releases have 12.5 frames per second, those are drawn twice at 25.
    final boolean european = doubleSpeed && getSectorsPerFrame(fileData) == EUROPEAN_SECTORS_PER_FRAME;
    final int sectorCount = european ? EUROPEAN_SECTORS_PER_FRAME : doubleSpeed ? 10 : 5;
    final int fps = european ? 25 : 15;
    skipTextDurationFrames = european ? EUROPEAN_SKIP_TEXT_FRAMES : RETAIL_SKIP_TEXT_FRAMES;
    repeatFrame = false;

    final byte[] demuxedRaw = new byte[2016 * sectorCount];
    final FrameHeader frameHeader = new FrameHeader(demuxedRaw);

    sector = 0;
    frame = 0;
    skipText = null;
    currentInputSource = null;
    skipTextFramesRemained = 0;
    isKeyboardInput = false;
    isControllerInput = false;

    oldFps = RENDERER.window().getFpsLimit();
    oldWidescreenMode = PLATFORM.beginMovie();
    oldProjectionSize.set(RENDERER.getNativeWidth(), RENDERER.getNativeHeight());
    oldClearColour.set(clearRed_8007a3a8, clearGreen_800bb104, clearBlue_800babc0);

    RENDERER.setProjectionSize(320, 240);
    RENDERER.api().clearColour(0.0f, 0.0f, 0.0f);

    source = AUDIO_THREAD.addSource(new GenericSource(AL_FORMAT_STEREO16, 37800));
    xaAdpcm = new XaAdpcm();
    volume = CONFIG.getConfig(CoreMod.FMV_VOLUME_CONFIG.get()) * CONFIG.getConfig(CoreMod.MASTER_VOLUME_CONFIG.get());

    registerSkipListeners();

    oldRenderer = RENDERER.setRenderCallback(() -> {
      if(shouldStop) {
        stop();
        return;
      }

      RENDERER.window().setFpsLimit(fps * Config.getGameSpeedMultiplier());
      PLATFORM.setInputTickRate(fps * Config.getGameSpeedMultiplier());

      if(repeatFrame) {
        repeatFrame = false;
        drawFrame();
        return;
      }

      int demuxedSize = 0;

      // Demultiplex the sectors
      Arrays.fill(demuxedRaw, (byte)0);
      for(int sectorIndex = 0, videoSectorIndex = 0; sectorIndex < sectorCount; sectorIndex++, sector++) {
        final int sectorOffset = sector * data.length;
        if(sectorOffset < 0 || sectorOffset + data.length > fileData.size()) {
          stop();
          return;
        }

        fileData.read(sectorOffset, data, 0, data.length);

        if(header.submode.isEof()) {
          stop();
          return;
        }

        final int submodeType = data[18] & 0xe;
        if(submodeType != 2 && submodeType != 4 && submodeType != 8) {
          continue;
        }

        final SectorHeader.TYPE sectorType = header.submode.getType();
        if(sectorType == SectorHeader.TYPE.DATA) {
          if(videoSectorIndex == 0) {
            demuxedSize = video.getDemuxedSize();
          }

          if(videoSectorIndex < sectorCount) {
            video.readSector(demuxedRaw, videoSectorIndex++);
          }
        }

        if(sectorType == SectorHeader.TYPE.AUDIO) {
          if(xaAdpcm == null) {
            xaAdpcm = new XaAdpcm();
          }
          final short[] decodedXaAdpcm = xaAdpcm.decodeSector(data, data[19]);

          // Halve the volume and apply configured FMV/master gain safely
          for(int i = 0; i < decodedXaAdpcm.length; i++) {
            decodedXaAdpcm[i] = (short)Math.clamp(Math.round((decodedXaAdpcm[i] >> 1) * volume), Short.MIN_VALUE, Short.MAX_VALUE);
          }

          if(source != null) {
            synchronized(source) {
              if(source.canBuffer()) {
                source.bufferOutput(decodedXaAdpcm);
              }
            }
          }
        }
      }

      if(demuxedSize < 10 || demuxedSize > demuxedRaw.length) {
        LOGGER.warn("Invalid FMV demuxed size %d (max %d) at sector %d; stopping FMV", demuxedSize, demuxedRaw.length, sector);
        stop();
        return;
      }

      final int frameWidth = frameHeader.getWidth();
      final int frameHeight = frameHeader.getHeight();
      final int compressedCodesSize = frameHeader.getCompressedCodesSize() & 0xffff;
      final int bitstreamStart = 10 + compressedCodesSize;

      if(frameWidth <= 0 || frameHeight <= 0 || frameWidth > MAX_RETAIL_FMV_DIM || frameHeight > MAX_RETAIL_FMV_DIM) {
        LOGGER.warn("Invalid FMV frame dimensions %dx%d at sector %d; stopping FMV", frameWidth, frameHeight, sector);
        stop();
        return;
      }

      if(bitstreamStart > demuxedSize || (bitstreamStart & 1) != 0) {
        LOGGER.warn("Invalid FMV bitstream start %d (demuxedSize=%d) at sector %d; stopping FMV", bitstreamStart, demuxedSize, sector);
        stop();
        return;
      }

      final int blockW = (frameWidth + 15) / 16;
      final int blockH = (frameHeight + 15) / 16;
      final int chromaW = blockW * 8;
      final int chromaH = blockH * 8;
      final int lumaW = blockW * 16;
      final int lumaH = blockH * 16;

      final int macroblockCount = blockW * blockH;
      final int uncompressedSize = macroblockCount * 6 * 2;
      ensureDecodeScratch(blockW, blockH, frameWidth, frameHeight, chromaW, chromaH, lumaW, lumaH, macroblockCount, uncompressedSize);

      // Decompress initial block codes with strict bounds checks
      int srcPos = 10;
      final int srcEnd = Math.min(demuxedSize, bitstreamStart);
      int dstPos = 0;

      outer:
      while(dstPos < uncompressedSize) {
        if(srcPos >= srcEnd) {
          LOGGER.warn("Unexpected EOF while decompressing FMV block codes at frame %d", frame);
          stop();
          return;
        }

        final int flags = demuxedRaw[srcPos++] & 0xff;
        int mask = 1;

        for(int bit = 0; bit < 8; bit++) {
          if((flags & mask) == 0) {
            if(srcPos >= srcEnd) {
              LOGGER.warn("Unexpected EOF in literal FMV block code at frame %d", frame);
              stop();
              return;
            }
            initialBlockCodesScratch[dstPos++] = demuxedRaw[srcPos++];
          } else {
            if(srcPos + 2 > srcEnd) {
              LOGGER.warn("Unexpected EOF in LZSS FMV block code at frame %d", frame);
              stop();
              return;
            }
            final int copySize = (demuxedRaw[srcPos++] & 0xff) + 3;
            int copyOffset = demuxedRaw[srcPos++] & 0xff;

            if((copyOffset & 0x80) != 0) {
              if(srcPos >= srcEnd) {
                LOGGER.warn("Unexpected EOF in extended LZSS offset at frame %d", frame);
                stop();
                return;
              }
              copyOffset = (copyOffset & 0x7f) << 8 | demuxedRaw[srcPos++] & 0xff;
            }

            copyOffset++;
            if(copyOffset <= 0 || copyOffset > dstPos) {
              LOGGER.warn("Invalid LZSS back-reference offset %d (pos=%d) at frame %d", copyOffset, dstPos, frame);
              stop();
              return;
            }

            final int toCopy = Math.min(copySize, uncompressedSize - dstPos);
            for(int i = 0; i < toCopy; i++) {
              initialBlockCodesScratch[dstPos] = initialBlockCodesScratch[dstPos - copyOffset];
              dstPos++;
            }
          }

          if(dstPos >= uncompressedSize) {
            break outer;
          }

          mask <<= 1;
        }
      }

      // Dequantize and apply inverse discrete cosine transform using reusable scratch arrays
      final ArrayBitReader bitReader = new ArrayBitReader(demuxedRaw, demuxedSize, true, bitstreamStart);
      final int halfUncompressed = uncompressedSize / 2;

      try {
        for(int macroblockIndex = 0; macroblockIndex < macroblockCount; macroblockIndex++) {
          for(int blockIndex = 0; blockIndex < 6; blockIndex++) { // for Cr, Cb, Y1, Y2, Y3, Y4
            Arrays.fill(coefficientsScratch, 0);
            int vectorPos = 0;

            final int codeIndex = macroblockIndex * 6 + blockIndex;
            final int initialCode = (initialBlockCodesScratch[codeIndex] & 0xff) << 8 | initialBlockCodesScratch[codeIndex + halfUncompressed] & 0xff;
            final int dc = initialCode << 22 >> 22; // 10-bit signed
            final int blockQuant = initialCode >>> 10; // 6-bit unsigned

            int nonZeroCount;
            if(dc != 0) {
              coefficientsScratch[0] = dc * quantizationMatrix[0];
              nonZeroCount = 1;
            } else {
              nonZeroCount = 0;
            }

            while(getNextVlc(vlcScratch, bitReader)) {
              vectorPos += vlcScratch.zeroes + 1;
              if(vectorPos > 63) {
                throw new MdecException.ReadCorruption("Too many AC coefficients codes (" + vectorPos + ')');
              }

              if(vlcScratch.coefficient != 0) {
                final int zigzagPos = reverseZigzag[vectorPos];
                coefficientsScratch[zigzagPos] = vlcScratch.coefficient * quantizationMatrix[zigzagPos] * blockQuant + 4 >> 3; // (int)Math.round(i / 8.0)
                nonZeroCount++;
              }
            }

            final int[] outputBuffer;
            int iOutOffset;
            final int iOutWidth;
            switch(blockIndex) {
              case 0 -> {
                outputBuffer = crScratch;
                iOutOffset = chromaMacroBlockOffsetLookup[macroblockIndex];
                iOutWidth = chromaW;
              }
              case 1 -> {
                outputBuffer = cbScratch;
                iOutOffset = chromaMacroBlockOffsetLookup[macroblockIndex];
                iOutWidth = chromaW;
              }
              default -> {
                outputBuffer = lumaScratch;
                iOutOffset = lumaBlockOffsetLookup[macroblockIndex * 4 + blockIndex - 2];
                iOutWidth = lumaW;
              }
            }

            if(nonZeroCount == 0) {
              for(int i = 0; i < 8; i++, iOutOffset += iOutWidth) {
                Arrays.fill(outputBuffer, iOutOffset, iOutOffset + 8, 0);
              }
            } else {
              idct(coefficientsScratch, 0, coefficientsScratch);

              // TODO: have IDCT write to the destination location directly
              for(int i = 0, iSrcOfs = 0; i < 8; i++, iSrcOfs += 8, iOutOffset += iOutWidth) {
                System.arraycopy(coefficientsScratch, iSrcOfs, outputBuffer, iOutOffset, 8);
              }
            }
          }
        }
      } catch(final MdecException.EndOfStream | MdecException.ReadCorruption e) {
        LOGGER.warn("FMV bitstream error at frame %d: %s; stopping FMV", frame, e.getMessage());
        stop();
        return;
      }

      // Build YCbCr pixel array
      readDecodedRgb(chromaW, lumaW, crScratch, cbScratch, lumaScratch, frameWidth, frameHeight, framePixelsScratch, 0, frameWidth);

      if(displayTexture == null || displayTexture.width != frameWidth || displayTexture.height != frameHeight) {
        if(displayTexture != null) {
          displayTexture.delete();
        }

        displayTexture = Texture.filteredEmpty("FMV", frameWidth, frameHeight);
      }

      if(texturedObj == null) {
        texturedObj = new QuadBuilder("FMV")
          .bpp(Bpp.BITS_24)
          .size(1.0f, 1.0f)
          .build();
      }

      displayTexture.use();
      displayTexture.data(0, 0, frameWidth, frameHeight, TextureDataType.UBYTE, framePixelsScratch);

      // The rumble data is made for 15 frames per second
      if(european) {
        for(int f = frame * 6 / 5; f < (frame + 1) * 6 / 5; f++) {
          tickRumble(f);
        }
      } else {
        tickRumble(frame);
      }

      frame++;
      repeatFrame = european;

      // European movies are the same picture stretched from 192 to 224 lines, for televisions with more lines
      displayHeight = european ? frameHeight * 6.0f / 7.0f : frameHeight;
      drawFrame();
    });
  }

  private static void drawFrame() {
    final float windowHeight = RENDERER.getNativeHeight();
    final float windowWidth = windowHeight * RENDERER.getRenderAspectRatio();

    final float scaleW = windowWidth / 320.0f;
    final float scaleH = windowHeight / displayHeight;
    final float scale = Math.min(scaleW, scaleH);

    final float w = 320.0f * scale;
    final float h = displayHeight * scale;

    final float l = (windowWidth - w) / 2.0f;
    final float t = (windowHeight - h) / 2.0f;

    transforms
      .translation(l, t, 100.0f)
      .scale(w, h, 1.0f)
    ;

    RENDERER.queueOrthoModel(texturedObj, transforms, QueuedModelStandard.class)
      .texture(displayTexture)
    ;

    handleSkipText();
    displaySkipText();

    DISCORD.tick();
  }

  /** Movies have the same number of sectors for every frame. The first sector of a frame has a header with the frame number. */
  private static int getSectorsPerFrame(final FileData file) {
    for(int i = 1; i <= EUROPEAN_SECTORS_PER_FRAME && (i + 1) * 2352 <= file.size(); i++) {
      final int offset = i * 2352 + SectorHeader.HEADER_SIZE;

      if(file.readInt(offset) == VIDEO_SECTOR_MAGIC && file.readUShort(offset + 0x4) == 0 && file.readInt(offset + 0x8) == 2) {
        return i;
      }
    }

    return 0;
  }

  private static void ensureDecodeScratch(final int blockW, final int blockH, final int frameWidth, final int frameHeight, final int chromaW, final int chromaH, final int lumaW, final int lumaH, final int macroblockCount, final int uncompressedSize) {
    if(cachedBlockW != blockW || cachedBlockH != blockH) {
      cachedBlockW = blockW;
      cachedBlockH = blockH;

      initialBlockCodesScratch = new byte[uncompressedSize];
      chromaMacroBlockOffsetLookup = new int[macroblockCount];
      lumaBlockOffsetLookup = new int[macroblockCount * 4];
      crScratch = new int[chromaW * chromaH];
      cbScratch = new int[chromaW * chromaH];
      lumaScratch = new int[lumaW * lumaH];

      // Build a table holding the starting index of every (macro)block in the output buffers
      int macroblockIndex = 0;
      for(int macroblockX = 0; macroblockX < blockW; macroblockX++) {
        for(int macroblockY = 0; macroblockY < blockH; macroblockY++) {
          chromaMacroBlockOffsetLookup[macroblockIndex] = macroblockX * 8 + macroblockY * 8 * chromaW;
          int blockIndex = 0;
          for(int blockX = 0; blockX < 2; blockX++) {
            for(int blockY = 0; blockY < 2; blockY++) {
              lumaBlockOffsetLookup[macroblockIndex * 4 + blockIndex] = macroblockX * 16 + blockY * 8 + (macroblockY * 16 + blockX * 8) * lumaW;
              blockIndex++;
            }
          }
          macroblockIndex++;
        }
      }
    }

    if(cachedFrameW != frameWidth || cachedFrameH != frameHeight) {
      cachedFrameW = frameWidth;
      cachedFrameH = frameHeight;
      framePixelsScratch = new int[frameWidth * frameHeight];
    }
  }

  private static void clearDecodeScratch() {
    cachedBlockW = -1;
    cachedBlockH = -1;
    cachedFrameW = -1;
    cachedFrameH = -1;
    initialBlockCodesScratch = null;
    chromaMacroBlockOffsetLookup = null;
    lumaBlockOffsetLookup = null;
    crScratch = null;
    cbScratch = null;
    lumaScratch = null;
    framePixelsScratch = null;
  }

  public static void stop() {
    isPlaying = false;
    if(playingHd) {
      playingHd = false;
      VideoPlayer.stop();
      cleanupHdState();
      return;
    }

    if(stopping) {
      return;
    }
    stopping = true;

    RENDERER.setRenderCallback(() -> {
      if(texturedObj != null) {
        texturedObj.delete();
        texturedObj = null;
      }

      if(displayTexture != null) {
        displayTexture.delete();
        displayTexture = null;
      }

      removeSkipListeners();

      PLATFORM.endMovie(oldWidescreenMode);
      RENDERER.setRenderCallback(oldRenderer);
      RENDERER.window().setFpsLimit(oldFps);
      PLATFORM.setInputTickRate(oldFps);
      RENDERER.setProjectionSize(oldProjectionSize.x, oldProjectionSize.y);
      clearRed_8007a3a8 = oldClearColour.x;
      clearGreen_800bb104 = oldClearColour.y;
      clearBlue_800babc0 = oldClearColour.z;

      oldRenderer = null;

      if(source != null) {
        AUDIO_THREAD.removeSource(source);
        source = null;
      }

      xaAdpcm = null;
      clearDecodeScratch();
      stopRumble(0);
      rumbleData = null;
      rumbleFrames = 0;
      skipText = null;
      currentInputSource = null;
      skipTextFramesRemained = 0;
      isKeyboardInput = false;
      isControllerInput = false;
      shouldStop = false;
      stopping = false;
    });
  }

  private static boolean getNextVlc(final VariableLengthCode vlc, final ArrayBitReader bitReader) {
    final int value = bitReader.peekUnsignedBits(BitStreamCode.LONGEST_BITSTREAM_CODE_17BITS);

    final ZeroRunLengthAc ac = AC_VARIABLE_LENGTH_CODES_MPEG1.lookup(value);
    if(ac == null) {
      throw new MdecException.ReadCorruption("Invalid AC VLC code: " + value);
    }
    bitReader.skipBits(ac.getBitLength());

    if(ac.isEndOfBlock()) {
      return false;
    }

    if(ac.isEscapeCode()) {
      vlc.zeroes = bitReader.readUnsignedBits(6);
      vlc.coefficient = bitReader.readSignedBits(10);
      return true;
    }

    vlc.zeroes = ac.getMdecCodeCopy().getTop6Bits();
    vlc.coefficient = ac.getMdecCodeCopy().getBottom10Bits();
    return true;
  }

  private static final long[] _aTemp = new long[64];
  private static void idct(final int[] idctMatrix, final int iOutputOffset, final int[] output) {
    long tempSum;
    int x;
    int y;
    int i;

    for(x = 0; x < 8; x++) {
      for(y = 0; y < 8; y++) {
        tempSum = 0;

        for(i = 0; i < 8; i++) {
          tempSum += (PSX_DEFAULT_COSINE_MATRIX[i * 8 + y] * idctMatrix[x + i * 8]);
        }

        _aTemp[x + y * 8] = tempSum;
      }
    }

    for(x = 0; x < 8; x++) {
      for(y = 0; y < 8; y++) {
        tempSum = 0;

        for(i = 0; i < 8; i++) {
          tempSum += _aTemp[i + y * 8] * PSX_DEFAULT_COSINE_MATRIX[x + i * 8];
        }

        output[iOutputOffset + x + y * 8] = (int)MathHelper.shrRound(tempSum, 32);
      }
    }
  }

  private static void readDecodedRgb(final int chromaW, final int lumaW, final int[] cr, final int[] cb, final int[] luma, final int destW, final int destH, final int[] dest, final int outStart, final int outStride) {
    final PsxYCbCr_int psxycc = yccScratch;
    final RGB rgb1 = rgb1Scratch, rgb2 = rgb2Scratch, rgb3 = rgb3Scratch, rgb4 = rgb4Scratch;

    final int W_x2 = lumaW * 2, iOutStride_x2 = outStride * 2;

    final int iDestWidthSub1 = destW - 1;
    final int iDestHeightSub1 = destH - 1;

    int iLumaLineOfsStart = 0, iChromaLineOfsStart = 0, iDestLineOfsStart = outStart;
    int iY = 0;
    for(; iY < iDestHeightSub1; iY += 2, iLumaLineOfsStart += W_x2, iChromaLineOfsStart += chromaW, iDestLineOfsStart += iOutStride_x2) {
      // writes 2 lines at a time
      int iSrcLumaOfs1 = iLumaLineOfsStart, iSrcLumaOfs2 = iLumaLineOfsStart + lumaW, iSrcChromaOfs = iChromaLineOfsStart, iDestOfs1 = iDestLineOfsStart, iDestOfs2 = iDestLineOfsStart + outStride;

      int iX = 0;
      for(; iX < iDestWidthSub1; iX += 2, iSrcChromaOfs++) {
        psxycc.cr = cr[iSrcChromaOfs];
        psxycc.cb = cb[iSrcChromaOfs];

        psxycc.y1 = luma[iSrcLumaOfs1++];
        psxycc.y2 = luma[iSrcLumaOfs1++];
        psxycc.y3 = luma[iSrcLumaOfs2++];
        psxycc.y4 = luma[iSrcLumaOfs2++];

        psxycc.toRgb(rgb1, rgb2, rgb3, rgb4);

        dest[iDestOfs1++] = rgb1.toArgb();
        dest[iDestOfs1++] = rgb2.toArgb();
        dest[iDestOfs2++] = rgb3.toArgb();
        dest[iDestOfs2++] = rgb4.toArgb();
      }

      if(iX < destW) {
        // if the width is odd, add 2 pixels
        psxycc.cr = cr[iSrcChromaOfs];
        psxycc.cb = cb[iSrcChromaOfs];

        psxycc.y1 = luma[iSrcLumaOfs1];
        psxycc.y2 = luma[iSrcLumaOfs1];
        psxycc.y3 = luma[iSrcLumaOfs2];
        psxycc.y4 = luma[iSrcLumaOfs2];

        psxycc.toRgb(rgb1, rgb2, rgb3, rgb4); // rgb2,4 ignored

        dest[iDestOfs1] = rgb1.toArgb();
        dest[iDestOfs2] = rgb3.toArgb();
      }
    }

    if(iY < destH) {
      // if the height is odd, write 1 line
      int iSrcLumaOfs1 = iLumaLineOfsStart, iSrcLumaOfs2 = iLumaLineOfsStart + lumaW, iSrcChromaOfs = iChromaLineOfsStart, iDestOfs1 = iDestLineOfsStart;

      int iX = 0;
      for(; iX < iDestWidthSub1; iX += 2, iSrcChromaOfs++) {
        psxycc.cr = cr[iSrcChromaOfs];
        psxycc.cb = cb[iSrcChromaOfs];

        psxycc.y1 = luma[iSrcLumaOfs1++];
        psxycc.y2 = luma[iSrcLumaOfs1++];
        psxycc.y3 = luma[iSrcLumaOfs2++];
        psxycc.y4 = luma[iSrcLumaOfs2++];

        psxycc.toRgb(rgb1, rgb2, rgb3, rgb4); // rgb3,4 ignored

        dest[iDestOfs1++] = rgb1.toArgb();
        dest[iDestOfs1++] = rgb2.toArgb();
      }

      if(iX < destW) {
        // if the width is odd, add 1 pixel
        psxycc.cr = cr[iSrcChromaOfs];
        psxycc.cb = cb[iSrcChromaOfs];

        psxycc.y1 = luma[iSrcLumaOfs1];
        psxycc.y2 = luma[iSrcLumaOfs1];
        psxycc.y3 = luma[iSrcLumaOfs2];
        psxycc.y4 = luma[iSrcLumaOfs2];

        psxycc.toRgb(rgb1, rgb2, rgb3, rgb4); // rgb2,3,4 ignored

        dest[iDestOfs1] = rgb1.toArgb();
      }
    }
  }
}
