package legend.game.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.StatFs;
import android.provider.Settings;
import android.provider.OpenableColumns;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import legend.game.unpacker.IsoReader;
import legend.game.unpacker.LanguageDisc;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * First-run setup screen: lets the user pick their four LoD disc images via
 * the system file picker, copies them into isos/, and reports which discs are
 * detected (using the same PVD serial check as the upstream unpacker). The
 * upstream unpacker itself still runs after Start — including its own
 * "waiting for disc" behaviour — this view only covers file staging.
 *
 * Lays out as two columns on wide screens (info/storage left, discs/actions
 * right) and a single scrolling column on narrow ones. All framework views —
 * the app targets API 26 so no appcompat/material widgets.
 */
public final class SetupView extends ScrollView {
  private static final String TAG = "SC-Setup";
  static final int PICK_ISOS = 41;

  private static final int COLOUR_BG = 0xff0e1116;
  private static final int COLOUR_SURFACE = 0xff1a2027;
  private static final int COLOUR_SURFACE_ALT = 0xff141a21;
  private static final int COLOUR_STROKE = 0xff2c3640;
  private static final int COLOUR_TEXT = 0xffe8eaed;
  private static final int COLOUR_DIM = 0xff9aa0a6;
  private static final int COLOUR_ACCENT = 0xff8ab4f8;
  private static final int COLOUR_ON_ACCENT = 0xff0b0e14;
  private static final int COLOUR_OK = 0xff7ee0a3;
  private static final int COLOUR_ERR = 0xffff8a80;
  private static final int COLOUR_RIPPLE = 0x22ffffff;

  private final Activity activity;
  private final File isosDir;
  private final Runnable onStart;

  private final DiscCard[] discCards = new DiscCard[4];
  private final List<LanguageCard> languageCards = new ArrayList<>();
  private final TextView unrecognized;
  private final Button startButton;
  private final LinearLayout importPanel;
  private final ProgressBar progressBar;
  private final TextView progressText;

  private final LinearLayout storageCard;
  private final TextView storageTitle;
  private final TextView storageBody;
  private final Button storageButton;
  private boolean storageGranted = true;

  private TextView saveLocSub;
  private String saveLocKey;
  private String saveLocPath;
  private TextView gameDataSub;
  private final TextView freeSpace;

  private final LinearLayout hdCard;
  private final TextView hdTitle;
  private final TextView hdBody;
  private final ProgressBar hdProgress;
  private final TextView hdMessage;
  private final Button hdButton;
  private final TextView hdStartNote;
  private boolean hdInstalled;
  /** Bytes an earlier download left behind. */
  private long hdSaved;
  private int discsFound;
  /** Space for the languages that will be unpacked */
  private long languageSpace;

  private volatile boolean cancelImport;
  private Thread importThread;
  private final java.util.concurrent.atomic.AtomicBoolean scanInFlight = new java.util.concurrent.atomic.AtomicBoolean(false);
  private final java.util.concurrent.ExecutorService scanExecutor = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
    final Thread t = new Thread(r, "setup-rescan");
    t.setDaemon(true);
    return t;
  });

  /** Re-scan isos/ periodically so files dropped in by other means show up. */
  private final Runnable rescanTick = new Runnable() {
    @Override
    public void run() {
      SetupView.this.rescan();
      SetupView.this.postDelayed(this, 2000);
    }
  };

  private final Runnable hdTick = new Runnable() {
    @Override
    public void run() {
      SetupView.this.updateHdCard();
      SetupView.this.postDelayed(this, 500);
    }
  };

  public SetupView(final Activity activity, final File isosDir, final Runnable onStart) {
    super(activity);
    this.activity = activity;
    this.isosDir = isosDir;
    this.onStart = onStart;

    this.setBackgroundColor(COLOUR_BG);
    this.setFillViewport(true);

    final int pad = this.dp(20);
    final int gap = this.dp(16);
    final boolean wide = this.getResources().getConfiguration().screenWidthDp >= 600;

    // --- Left column: header, storage access card, notes --------------------

    final LinearLayout left = new LinearLayout(activity);
    left.setOrientation(LinearLayout.VERTICAL);

    final TextView title = this.text("Limitless Dragoon", COLOUR_TEXT, 26, true);
    left.addView(title);

    final TextView subtitle = this.text("Legend of Dragoon on Android", COLOUR_DIM, 14, false);
    subtitle.setPadding(0, this.dp(2), 0, this.dp(10));
    left.addView(subtitle);

    this.hdCard = new LinearLayout(activity);
    this.hdCard.setOrientation(LinearLayout.VERTICAL);
    this.hdCard.setBackground(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1));
    this.hdCard.setPadding(pad, pad, pad, pad);
    this.hdTitle = this.text("HD art (optional)", COLOUR_TEXT, 15, true);
    this.hdCard.addView(this.hdTitle);
    this.hdBody = this.text("", COLOUR_DIM, 13, false);
    this.hdBody.setPadding(0, this.dp(6), 0, 0);
    this.hdCard.addView(this.hdBody);
    this.hdProgress = this.progressBar();
    this.hdProgress.setMax(1000);
    this.hdCard.addView(this.hdProgress, this.barLayout());
    this.hdMessage = this.text("", COLOUR_ERR, 13, false);
    this.hdMessage.setPadding(0, this.dp(6), 0, 0);
    this.hdCard.addView(this.hdMessage);
    this.hdButton = this.secondaryButton("");
    this.hdButton.setOnClickListener(v -> this.pressHdButton());
    final LinearLayout.LayoutParams hdButtonLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    hdButtonLp.topMargin = this.dp(12);
    this.hdCard.addView(this.hdButton, hdButtonLp);

    // First on the screen for players who only came back for the art
    final boolean hdFirst = AndroidEnv.gameUnpacked();
    final LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    hdLp.bottomMargin = this.dp(12);
    if(hdFirst) {
      left.addView(this.hdCard, hdLp);
    }

    // Shared-storage access card — the always-visible fallback for the
    // one-time prompt, kept up to date by rescan().
    this.storageCard = new LinearLayout(activity);
    this.storageCard.setOrientation(LinearLayout.VERTICAL);
    this.storageCard.setBackground(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1));
    this.storageCard.setPadding(pad, pad, pad, pad);
    left.addView(this.storageCard);

    this.storageTitle = this.text("Shared storage", COLOUR_TEXT, 15, true);
    this.storageCard.addView(this.storageTitle);

    this.storageBody = this.text("", COLOUR_DIM, 13, false);
    this.storageBody.setPadding(0, this.dp(6), 0, 0);
    this.storageCard.addView(this.storageBody);

    this.storageButton = this.secondaryButton("Enable access");
    final LinearLayout.LayoutParams storageButtonLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    storageButtonLp.topMargin = this.dp(12);
    this.storageCard.addView(this.storageButton, storageButtonLp);
    this.storageButton.setOnClickListener(v -> this.requestStorageAccess());
    this.storageGranted = AndroidEnv.hasSharedStorageAccess();
    this.updateStorageCard();

    // Compatibility-renderer toggle: forces the ES 3.1 path and skips
    // shader binary caching / warmup for GPUs with buggy GLES drivers.
    final LinearLayout compatCard = this.toggleCard(
      "Compatibility renderer",
      "Use if the game freezes, crashes, or graphics look wrong. Applies on next launch.",
      GlesCompat.compatMode(),
      GlesCompat::setCompatMode
    );
    final LinearLayout.LayoutParams compatLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    compatLp.topMargin = this.dp(12);
    left.addView(compatCard, compatLp);

    // Debug-logging toggle: lets users who freeze before reaching the
    // in-game Options menu enable verbose debug-<ts>.log capture.
    final LinearLayout debugCard = this.toggleCard(
      "Debug logging",
      "Write a verbose log to Documents/Limitless Dragoon/logs for bug reports.",
      AndroidEnv.debugLogging(),
      AndroidEnv::setDebugLogging
    );
    final LinearLayout.LayoutParams debugLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    debugLp.topMargin = this.dp(12);
    left.addView(debugCard, debugLp);

    // Save-location picker: internal app storage vs shared Documents vs SD
    // card. Always shown — internal storage is always a valid choice.
    final LinearLayout savesCard = new LinearLayout(activity);
    savesCard.setOrientation(LinearLayout.HORIZONTAL);
    savesCard.setGravity(Gravity.CENTER_VERTICAL);
    savesCard.setBackground(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1));
    savesCard.setPadding(pad, this.dp(10), pad, this.dp(10));
    final LinearLayout.LayoutParams savesLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    savesLp.topMargin = this.dp(12);
    left.addView(savesCard, savesLp);

    final LinearLayout savesText = new LinearLayout(activity);
    savesText.setOrientation(LinearLayout.VERTICAL);
    savesCard.addView(savesText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

    savesText.addView(this.text("Save location", COLOUR_TEXT, 15, true));
    this.saveLocSub = this.text("", COLOUR_DIM, 12, false);
    this.saveLocSub.setPadding(0, this.dp(2), 0, 0);
    savesText.addView(this.saveLocSub);

    final Button saveLocButton = this.secondaryButton("Change");
    saveLocButton.setOnClickListener(v -> this.pickSaveLocation());
    savesCard.addView(saveLocButton);
    this.updateSaveLocationCard();

    // Game-data location: where the multi-GB unpacked files/ tree lives.
    // Only shown while a removable volume exists — internal is the only
    // option otherwise, so the card is noise without one.
    if(AndroidEnv.dataRootFor("sd") != null) {
      final LinearLayout dataCard = new LinearLayout(activity);
      dataCard.setOrientation(LinearLayout.HORIZONTAL);
      dataCard.setGravity(Gravity.CENTER_VERTICAL);
      dataCard.setBackground(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1));
      dataCard.setPadding(pad, this.dp(10), pad, this.dp(10));
      final LinearLayout.LayoutParams dataLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
      dataLp.topMargin = this.dp(12);
      left.addView(dataCard, dataLp);

      final LinearLayout dataText = new LinearLayout(activity);
      dataText.setOrientation(LinearLayout.VERTICAL);
      dataCard.addView(dataText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

      dataText.addView(this.text("Game data location", COLOUR_TEXT, 15, true));
      this.gameDataSub = this.text("", COLOUR_DIM, 12, false);
      this.gameDataSub.setPadding(0, this.dp(2), 0, 0);
      dataText.addView(this.gameDataSub);

      final Button dataLocButton = this.secondaryButton("Change");
      dataLocButton.setOnClickListener(v -> this.pickGameDataLocation());
      dataCard.addView(dataLocButton);
      this.updateGameDataCard();
    }

    final TextView gpuNote = this.text("If the game closes while starting up, open it again — it retries in a compatibility mode automatically. Crash and debug logs live in Documents/Limitless Dragoon/logs.", COLOUR_DIM, 12, false);
    gpuNote.setPadding(0, this.dp(14), 0, 0);
    left.addView(gpuNote);

    this.freeSpace = this.text("", COLOUR_DIM, 12, false);
    this.freeSpace.setPadding(0, this.dp(8), 0, 0);
    left.addView(this.freeSpace);

    // --- Right column: disc cards, actions, import progress -----------------

    final LinearLayout right = new LinearLayout(activity);
    right.setOrientation(LinearLayout.VERTICAL);

    final TextView discsLabel = this.text("GAME DISCS", COLOUR_DIM, 12, true);
    discsLabel.setLetterSpacing(0.08f);
    discsLabel.setPadding(0, 0, 0, this.dp(8));
    right.addView(discsLabel);

    for(int i = 0; i < 4; i++) {
      final DiscCard card = this.discCard(i + 1);
      this.discCards[i] = card;
      final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
      lp.bottomMargin = this.dp(6);
      right.addView(card.root, lp);
    }

    for(final LanguageDisc language : LanguageDisc.ALL) {
      final LanguageCard card = this.languageCard(language);
      this.languageCards.add(card);
      final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
      lp.bottomMargin = this.dp(6);
      right.addView(card.root, lp);
    }

    this.unrecognized = this.text("", COLOUR_ERR, 12, false);
    this.unrecognized.setPadding(0, 0, 0, this.dp(8));
    this.unrecognized.setVisibility(GONE);
    right.addView(this.unrecognized);

    if(!hdFirst) {
      hdLp.topMargin = this.dp(6);
      hdLp.bottomMargin = this.dp(6);
      right.addView(this.hdCard, hdLp);
    }

    final LinearLayout buttons = new LinearLayout(activity);
    buttons.setOrientation(LinearLayout.HORIZONTAL);
    buttons.setPadding(0, this.dp(6), 0, 0);
    right.addView(buttons);

    final Button pick = this.secondaryButton("Select disc images");
    pick.setOnClickListener(v -> this.launchPicker());
    final LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    pickLp.rightMargin = this.dp(6);
    buttons.addView(pick, pickLp);

    this.startButton = this.primaryButton("Start");
    this.startButton.setOnClickListener(v -> this.startWithNotice());
    final LinearLayout.LayoutParams startLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    startLp.leftMargin = this.dp(6);
    buttons.addView(this.startButton, startLp);

    this.hdStartNote = this.text("Pause the HD art download to play, or wait until it's done.", COLOUR_DIM, 13, false);
    this.hdStartNote.setGravity(Gravity.CENTER);
    buttons.addView(this.hdStartNote, startLp);

    this.importPanel = new LinearLayout(activity);
    this.importPanel.setOrientation(LinearLayout.VERTICAL);
    this.importPanel.setPadding(pad, pad, pad, pad);
    this.importPanel.setBackground(this.rounded(COLOUR_SURFACE_ALT, 14, COLOUR_STROKE, 1));
    this.importPanel.setVisibility(GONE);
    final LinearLayout.LayoutParams importLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    importLp.topMargin = this.dp(12);
    right.addView(this.importPanel, importLp);

    this.progressBar = this.progressBar();
    this.progressBar.setMax(1000);
    this.importPanel.addView(this.progressBar, this.barLayout());

    this.progressText = this.text("", COLOUR_TEXT, 13, false);
    this.progressText.setPadding(0, this.dp(6), 0, 0);
    this.importPanel.addView(this.progressText);

    final Button cancel = this.secondaryButton("Cancel import");
    cancel.setOnClickListener(v -> this.cancelImport = true);
    final LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    cancelLp.topMargin = this.dp(8);
    this.importPanel.addView(cancel, cancelLp);

    // --- Layout -----------------------------------------------------------

    if(wide) {
      final LinearLayout columns = new LinearLayout(activity);
      columns.setOrientation(LinearLayout.HORIZONTAL);
      columns.setPadding(pad, pad, pad, pad);
      columns.setGravity(Gravity.CENTER_HORIZONTAL);
      this.addView(columns);

      left.setPadding(0, 0, gap / 2, 0);
      final LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2);
      columns.addView(left, leftLp);

      right.setPadding(gap / 2, 0, 0, 0);
      final LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3);
      columns.addView(right, rightLp);
    } else {
      final LinearLayout content = new LinearLayout(activity);
      content.setOrientation(LinearLayout.VERTICAL);
      content.setPadding(pad, pad, pad, pad);
      this.addView(content);
      content.addView(left);
      right.setPadding(0, this.dp(20), 0, 0);
      content.addView(right);
    }

    this.rescan();
    this.postDelayed(this.rescanTick, 2000);
    this.hdTick.run();
    this.post(this::maybePromptStorage);
  }

  @Override
  protected void onDetachedFromWindow() {
    this.cancelImport = true;
    this.removeCallbacks(this.rescanTick);
    this.removeCallbacks(this.hdTick);
    this.scanExecutor.shutdownNow();
    super.onDetachedFromWindow();
  }

  // ------------------------------------------------------------------
  // UI helpers
  // ------------------------------------------------------------------

  private TextView text(final String label, final int colour, final int sp, final boolean bold) {
    final TextView view = new TextView(this.activity);
    view.setText(label);
    view.setTextColor(colour);
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    if(bold) {
      view.getPaint().setFakeBoldText(true);
    }
    return view;
  }

  private GradientDrawable rounded(final int colour, final int radiusDp, final int strokeColour, final int strokeDp) {
    final GradientDrawable drawable = new GradientDrawable();
    drawable.setColor(colour);
    drawable.setCornerRadius(this.dp(radiusDp));
    if(strokeDp > 0) {
      drawable.setStroke(this.dp(strokeDp), strokeColour);
    }
    return drawable;
  }

  private ProgressBar progressBar() {
    final ProgressBar bar = new ProgressBar(this.activity, null, android.R.attr.progressBarStyleHorizontal);
    final LayerDrawable layers = new LayerDrawable(new Drawable[] {
      this.rounded(COLOUR_STROKE, 4, 0, 0),
      new ClipDrawable(this.rounded(COLOUR_ACCENT, 4, 0, 0), Gravity.START, ClipDrawable.HORIZONTAL),
    });
    layers.setId(0, android.R.id.background);
    layers.setId(1, android.R.id.progress);
    bar.setProgressDrawable(layers);
    return bar;
  }

  private LinearLayout.LayoutParams barLayout() {
    final LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, this.dp(8));
    layout.topMargin = this.dp(8);
    return layout;
  }

  private RippleDrawable ripple(final GradientDrawable content) {
    return new RippleDrawable(ColorStateList.valueOf(COLOUR_RIPPLE), content, null);
  }

  private Button primaryButton(final String label) {
    final Button button = new Button(this.activity);
    button.setText(label);
    button.setAllCaps(false);
    button.setTextColor(COLOUR_ON_ACCENT);
    button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
    button.getPaint().setFakeBoldText(true);
    button.setBackground(this.ripple(this.rounded(COLOUR_ACCENT, 24, 0, 0)));
    button.setPadding(this.dp(20), 0, this.dp(20), 0);
    button.setMinHeight(this.dp(44));
    return button;
  }

  private Button secondaryButton(final String label) {
    final Button button = new Button(this.activity);
    button.setText(label);
    button.setAllCaps(false);
    button.setTextColor(COLOUR_ACCENT);
    button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
    button.setBackground(this.ripple(this.rounded(0, 24, COLOUR_STROKE, 1)));
    button.setPadding(this.dp(20), 0, this.dp(20), 0);
    button.setMinHeight(this.dp(44));
    return button;
  }

  /**
   * Whole-card toggle with a styled ON/OFF pill. Avoids android.widget.Switch,
   * which renders as tiny unstyled black text under Theme.NoTitleBar.Fullscreen.
   */
  private LinearLayout toggleCard(final String title, final String subtitle, final boolean initial, final java.util.function.Consumer<Boolean> onToggle) {
    final LinearLayout card = new LinearLayout(this.activity);
    card.setOrientation(LinearLayout.HORIZONTAL);
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setBackground(this.ripple(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1)));
    card.setPadding(this.dp(20), this.dp(12), this.dp(20), this.dp(12));
    card.setClickable(true);
    card.setFocusable(true);

    final LinearLayout text = new LinearLayout(this.activity);
    text.setOrientation(LinearLayout.VERTICAL);
    card.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

    text.addView(this.text(title, COLOUR_TEXT, 15, true));
    final TextView sub = this.text(subtitle, COLOUR_DIM, 12, false);
    sub.setPadding(0, this.dp(2), 0, 0);
    text.addView(sub);

    final TextView pill = new TextView(this.activity);
    pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
    pill.setGravity(Gravity.CENTER);
    pill.getPaint().setFakeBoldText(true);
    pill.setMinWidth(this.dp(56));
    pill.setMinHeight(this.dp(32));
    pill.setPadding(this.dp(12), 0, this.dp(12), 0);
    final LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    pillLp.leftMargin = this.dp(12);
    card.addView(pill, pillLp);

    final boolean[] state = {initial};
    final Runnable render = () -> {
      if(state[0]) {
        pill.setText("ON");
        pill.setTextColor(COLOUR_ON_ACCENT);
        pill.setBackground(this.rounded(COLOUR_ACCENT, 16, 0, 0));
      } else {
        pill.setText("OFF");
        pill.setTextColor(COLOUR_DIM);
        pill.setBackground(this.rounded(COLOUR_SURFACE_ALT, 16, COLOUR_STROKE, 1));
      }
    };
    render.run();

    card.setOnClickListener(v -> {
      state[0] = !state[0];
      render.run();
      onToggle.accept(state[0]);
    });

    return card;
  }

  private static final class DiscCard {
    LinearLayout root;
    TextView badge;
    TextView title;
    TextView sub;
  }

  private DiscCard discCard(final int disc) {
    final DiscCard card = new DiscCard();

    card.root = new LinearLayout(this.activity);
    card.root.setOrientation(LinearLayout.HORIZONTAL);
    card.root.setGravity(Gravity.CENTER_VERTICAL);
    card.root.setBackground(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1));
    card.root.setPadding(this.dp(14), this.dp(9), this.dp(14), this.dp(9));
    card.root.setOnClickListener(v -> this.launchPicker());
    final TypedValue selectable = new TypedValue();
    this.activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true);
    card.root.setForeground(this.activity.getDrawable(selectable.resourceId));

    card.badge = new TextView(this.activity);
    card.badge.setText(String.valueOf(disc));
    card.badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
    card.badge.setGravity(Gravity.CENTER);
    card.badge.getPaint().setFakeBoldText(true);
    card.badge.setBackground(this.rounded(COLOUR_SURFACE_ALT, 22, COLOUR_STROKE, 1));
    card.root.addView(card.badge, new LinearLayout.LayoutParams(this.dp(40), this.dp(40)));

    final LinearLayout lines = new LinearLayout(this.activity);
    lines.setOrientation(LinearLayout.VERTICAL);
    lines.setPadding(this.dp(14), 0, 0, 0);
    card.root.addView(lines, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

    card.title = this.text("Disc " + disc, COLOUR_TEXT, 14, true);
    lines.addView(card.title);

    card.sub = this.text("", COLOUR_DIM, 12, false);
    card.sub.setSingleLine(true);
    card.sub.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
    lines.addView(card.sub);

    return card;
  }

  private static final class LanguageCard {
    LanguageDisc language;
    LinearLayout root;
    TextView title;
    TextView sub;
  }

  private LanguageCard languageCard(final LanguageDisc language) {
    final LanguageCard card = new LanguageCard();
    card.language = language;

    card.root = new LinearLayout(this.activity);
    card.root.setOrientation(LinearLayout.VERTICAL);
    card.root.setBackground(this.rounded(COLOUR_SURFACE, 14, COLOUR_STROKE, 1));
    card.root.setPadding(this.dp(14), this.dp(9), this.dp(14), this.dp(9));
    card.root.setOnClickListener(v -> this.launchPicker());
    final TypedValue selectable = new TypedValue();
    this.activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true);
    card.root.setForeground(this.activity.getDrawable(selectable.resourceId));

    card.title = this.text(LanguageDiscs.name(language) + " discs (optional)", COLOUR_TEXT, 14, true);
    card.root.addView(card.title);

    card.sub = this.text("", COLOUR_DIM, 12, false);
    card.root.addView(card.sub);

    return card;
  }

  private void updateLanguageCard(final LanguageCard card, final Set<String> found) {
    final String name = LanguageDiscs.name(card.language);
    final LanguageDiscs.State state = LanguageDiscs.state(card.language, found, LanguageDiscs.installed(card.language));

    card.sub.setText(switch(state) {
      case NONE -> "Do you have the four " + name + " discs too? Add them for " + name + " text, voices and movies. Tap to choose.";
      case INCOMPLETE -> {
        final List<Integer> missing = LanguageDiscs.missing(card.language, found);
        final StringBuilder text = new StringBuilder("Still missing: disc ").append(missing.get(0));
        for(int i = 1; i < missing.size(); i++) {
          text.append(i == missing.size() - 1 ? " and " : ", ").append(missing.get(i));
        }
        yield text.append(". You can play without them.").toString();
      }
      case NEEDS_US -> "All four discs found. The four US discs are needed too. If you deleted them, please add them again.";
      case READY -> "All four discs found. " + name + " is added when you press Start. Then choose it under Language in the game's options.";
      case INSTALLED -> name + " is installed. Choose it under Language in the game's options. You don't need the " + name + " discs anymore.";
    });
    card.title.setTextColor(state == LanguageDiscs.State.READY || state == LanguageDiscs.State.INSTALLED ? COLOUR_OK : COLOUR_TEXT);
    card.sub.setTextColor(state == LanguageDiscs.State.NEEDS_US ? COLOUR_ERR : COLOUR_DIM);
  }

  private void updateStorageCard() {
    if(this.storageGranted) {
      this.storageTitle.setText("Shared storage enabled");
      this.storageTitle.setTextColor(COLOUR_OK);
      this.storageBody.setText("ISOs and Saves live in Documents/Limitless Dragoon by default — add files with any file manager and they're picked up automatically.");
      this.storageButton.setVisibility(GONE);
    } else {
      this.storageTitle.setText("Enable shared storage");
      this.storageTitle.setTextColor(COLOUR_TEXT);
      this.storageBody.setText("Optional: creates Documents/Limitless Dragoon folders so you can drop in disc images with a file manager, and keeps saves safe if the app is uninstalled.");
      this.storageButton.setVisibility(VISIBLE);
    }
  }

  /**
   * One-time prompt for shared storage access on first run. The card's
   * "Enable access" button remains afterwards as the fallback entry point.
   */
  private void maybePromptStorage() {
    final File shown = new File(this.activity.getFilesDir(), "storage-prompt-shown");
    if(AndroidEnv.hasSharedStorageAccess() || shown.isFile()) {
      return;
    }

    new AlertDialog.Builder(this.activity, android.R.style.Theme_Material_Dialog_Alert)
      .setTitle("Enable shared storage?")
      .setMessage("Limitless Dragoon can use Documents/Limitless Dragoon for disc images and saves, so you can manage files with any file manager and keep saves if the app is uninstalled.\n\nYou can also do this later from the setup screen.")
      .setPositiveButton("Enable access", (d, w) -> {
        this.markShown(shown);
        this.requestStorageAccess();
      })
      .setNegativeButton("Not now", (d, w) -> this.markShown(shown))
      .show();
  }

  private void markShown(final File flag) {
    try {
      //noinspection ResultOfMethodCallIgnored
      flag.createNewFile();
    } catch(final IOException ignored) { }
  }

  /**
   * First Start press shows a one-time heads-up about the automatic GL
   * fallback and the ANGLE workaround, so a crash at first boot isn't read
   * as "the app is just broken" on unsupported GPUs.
   */
  private void startWithNotice() {
    final File shown = new File(this.activity.getFilesDir(), "gl-notice-shown");
    if(shown.isFile()) {
      this.onStart.run();
      return;
    }

    new AlertDialog.Builder(this.activity, android.R.style.Theme_Material_Dialog_Alert)
      .setTitle("Graphics compatibility")
      .setMessage("If the game closes itself while starting up, open it again — it " +
        "automatically retries in a safer graphics mode.\n\nIf it still won't start, " +
        "try the ANGLE graphics driver in Developer Options → Preferred graphics " +
        "driver, and attach the logs from Documents/Limitless Dragoon/logs when " +
        "reporting problems.")
      .setPositiveButton("Start", (d, w) -> {
        this.markShown(shown);
        this.onStart.run();
      })
      .setCancelable(false)
      .show();
  }

  // ------------------------------------------------------------------
  // HD art
  // ------------------------------------------------------------------

  private static final long GB = 1 << 30;
  private static final long GAME_DATA_SIZE = 3 * GB;
  private static final long DISC_SIZE = GB * 6 / 10;

  /** Looks at the files again: what is installed, what is left and the space for it. */
  private void rescanHdArt() {
    if(HdArtService.download() == null) {
      this.hdInstalled = HdArtService.installed();
      this.hdSaved = this.hdInstalled ? 0 : new HdArtDownload(HdArtService.source(), this.activity.getFilesDir()).done();
    }

    String text = "Free space: " + HdArtService.gb(this.freeBytes()) + " GB.";
    if(!AndroidEnv.gameUnpacked()) {
      text += " The game needs about " + HdArtService.gb(this.discSpace() + GAME_DATA_SIZE + this.languageSpace) + " GB.";
    }
    if(!this.hdInstalled) {
      final HdArtDownload download = HdArtService.download();
      final long done = download != null ? download.done() : this.hdSaved;
      text += " HD art needs " + (done > 0 ? "another " : "") + HdArtService.gb(HdArtService.source().total() - done) + " GB, if you want it.";
    }
    this.freeSpace.setText(text);
  }

  /** Space for the copies of the discs that aren't on the phone yet. */
  private long discSpace() {
    return (4 - this.discsFound) * DISC_SIZE;
  }

  private long freeBytes() {
    return new StatFs(this.activity.getFilesDir().getAbsolutePath()).getAvailableBytes();
  }

  private void updateHdCard() {
    final HdArtDownload download = HdArtService.download();
    final boolean running = download != null;
    if(this.hdStartNote.getVisibility() == VISIBLE && !running) {
      this.rescanHdArt();
    }
    this.startButton.setVisibility(running ? GONE : VISIBLE);
    this.hdStartNote.setVisibility(running ? VISIBLE : GONE);

    final long done = running ? download.done() : this.hdSaved;
    final boolean started = running || done > 0;
    final String message = running && download.waiting() ? "Connection lost. Trying again..." : HdArtService.message();

    if(this.hdInstalled) {
      this.hdTitle.setText("HD art is installed");
      this.hdTitle.setTextColor(COLOUR_OK);
      this.hdBody.setVisibility(GONE);
    } else if(started) {
      this.hdBody.setText(HdArtService.progress(done) + (running ? "" : ", paused"));
    } else {
      this.hdBody.setText("Sharper characters, places and menus. It's a " + HdArtService.gb(HdArtService.source().total())
        + " GB download. You can also play without it and get it later: hold the app's icon and tap \"Setup and HD art\".");
    }

    this.hdProgress.setProgress((int)(done * 1000 / HdArtService.source().total()));
    this.hdProgress.setVisibility(started && !this.hdInstalled ? VISIBLE : GONE);
    this.hdMessage.setText(message);
    this.hdMessage.setVisibility(message.isEmpty() || this.hdInstalled ? GONE : VISIBLE);
    this.hdButton.setVisibility(this.hdInstalled ? GONE : VISIBLE);
    this.hdButton.setEnabled(!running || !download.pausing());
    this.hdButton.setText(!started ? "Download HD art" : !running ? "Continue" : download.pausing() ? "Pausing..." : "Pause");
  }

  private void pressHdButton() {
    final HdArtDownload download = HdArtService.download();
    if(download != null) {
      download.pause();
      this.updateHdCard();
      return;
    }

    final long left = HdArtService.source().total() - this.hdSaved;
    // Unpacking the game comes after this and needs its own space
    final boolean gameToo = !AndroidEnv.gameUnpacked();
    final boolean sameStorage = AndroidEnv.gameDataRoot().equals(this.activity.getFilesDir());
    final long game = gameToo ? this.discSpace() + (sameStorage ? GAME_DATA_SIZE + this.languageSpace : 0) : 0;
    final long missing = left + GB + game - this.freeBytes();
    if(missing > 0) {
      this.hdDialog("Not enough space", "Please free up " + HdArtService.gb(missing + GB / 10) + " GB on your phone, then try again."
        + (gameToo ? " This includes space for the game itself." : ""))
        .setPositiveButton("OK", null)
        .show();
    } else if(HdArtService.onMobileData(this.activity)) {
      this.hdDialog("Use mobile data?", "You're on mobile data. The art is " + HdArtService.gb(HdArtService.source().total()) + " GB"
        + (this.hdSaved > 0 ? ", with " + HdArtService.gb(left) + " GB left" : "") + ". Wi-Fi is better for this.")
        .setPositiveButton("Download anyway", (d, w) -> this.startHdDownload(true))
        .setNegativeButton("Not now", null)
        .show();
    } else {
      this.startHdDownload(false);
    }
  }

  private AlertDialog.Builder hdDialog(final String title, final String message) {
    return new AlertDialog.Builder(this.activity, android.R.style.Theme_Material_Dialog_Alert).setTitle(title).setMessage(message);
  }

  private void startHdDownload(final boolean meteredAllowed) {
    // Only for the progress notification, the download runs without it too
    if(Build.VERSION.SDK_INT >= 33 && this.activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
      this.activity.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 43);
    }
    HdArtService.start(this.activity, meteredAllowed);
  }

  // ------------------------------------------------------------------
  // Picker + import
  // ------------------------------------------------------------------

  /** All-files access for the public Documents folders (or legacy WRITE on API <=28). */
  private void requestStorageAccess() {
    if(Build.VERSION.SDK_INT >= 30) {
      try {
        this.activity.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
          Uri.parse("package:" + this.activity.getPackageName())));
      } catch(final ActivityNotFoundException e) {
        this.activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
      }
    } else {
      this.activity.requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, 42);
    }
  }

  private void launchPicker() {
    if(this.importThread != null) {
      return;
    }

    final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
      .addCategory(Intent.CATEGORY_OPENABLE)
      .setType("*/*")
      .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    try {
      this.activity.startActivityForResult(intent, PICK_ISOS);
    } catch(final ActivityNotFoundException e) {
      AndroidEnv.toast("No file picker available on this device.");
    }
  }

  /** Called from MainActivity.onActivityResult while this view is showing. */
  public void onPickerResult(final int requestCode, final int resultCode, final Intent data) {
    if(requestCode != PICK_ISOS || resultCode != Activity.RESULT_OK || data == null) {
      return;
    }

    final List<Uri> uris = new ArrayList<>();
    final ClipData clip = data.getClipData();
    if(clip != null) {
      for(int i = 0; i < clip.getItemCount(); i++) {
        uris.add(clip.getItemAt(i).getUri());
      }
    } else if(data.getData() != null) {
      uris.add(data.getData());
    }

    if(!uris.isEmpty()) {
      this.importUris(uris);
    }
  }

  private void importUris(final List<Uri> uris) {
    if(this.importThread != null) {
      return;
    }

    this.cancelImport = false;
    this.showImportUi(true);
    this.importThread = new Thread(() -> {
      for(int i = 0; i < uris.size() && !this.cancelImport; i++) {
        this.copyIso(uris.get(i), i + 1, uris.size());
      }

      this.post(() -> {
        this.importThread = null;
        this.showImportUi(false);
        this.rescan();
      });
    }, "iso-import");
    this.importThread.start();
  }

  private void copyIso(final Uri uri, final int index, final int count) {
    String name = null;
    long size = -1;
    try(final Cursor cursor = this.activity.getContentResolver().query(uri, null, null, null, null)) {
      if(cursor != null && cursor.moveToFirst()) {
        final int nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
        final int sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE);
        if(nameCol >= 0) {
          name = cursor.getString(nameCol);
        }
        if(sizeCol >= 0) {
          size = cursor.getLong(sizeCol);
        }
      }
    } catch(final RuntimeException e) {
      Log.w(TAG, "Failed to query picked file metadata", e);
    }

    if(name == null || name.isEmpty()) {
      name = "disc-" + index + ".bin";
    }
    name = new File(name).getName(); // strip any path components

    // When shared storage access is granted, stage into Documents/Severed
    // Chains/ISOs so the files stay user-managed; the unpacker scans both.
    final File destDir = AndroidEnv.isoDestDir();
    //noinspection ResultOfMethodCallIgnored
    destDir.mkdirs();

    final File existing = new File(destDir, name);
    File part = null;
    try {
      // Patched discs often retain both the retail filename and byte count.
      if(existing.isFile() && existing.length() > 0 && (size <= 0 || existing.length() == size)
          && this.matchesPickedFile(uri, existing)) {
        this.updateProgress(index, count, name + " already imported", 1.0f);
        return;
      }
      if(this.cancelImport) {
        return;
      }

      // Never truncate a user's existing .part file in shared storage.
      part = File.createTempFile(".iso-", ".part", destDir);
      long copied = 0;
      try(final InputStream in = this.activity.getContentResolver().openInputStream(uri);
          final FileOutputStream out = new FileOutputStream(part)) {
        if(in == null) {
          throw new IOException("Could not open picked file");
        }

        final byte[] buffer = new byte[256 * 1024];
        long nextUpdate = 0;
        int read;
        while(!this.cancelImport && (read = in.read(buffer)) >= 0) {
          out.write(buffer, 0, read);
          copied += read;
          final long now = android.os.SystemClock.uptimeMillis();
          if(now >= nextUpdate) {
            nextUpdate = now + 100;
            if(size > 0) {
              this.updateProgress(index, count, name, copied / (float)size);
            } else {
              this.updateProgress(index, count, name + " (" + copied / 1_048_576 + " MB)", -1);
            }
          }
        }
      }

      if(this.cancelImport || copied == 0 || (size > 0 ? copied != size : !hasCompleteDiscVolume(part, copied))) {
        this.updateProgress(index, count, this.cancelImport ? "Import cancelled" : "Import truncated — try again", -1);
        return;
      }

      final File dest = existing.exists() ? this.uniqueName(destDir, name) : existing;
      Files.move(part.toPath(), dest.toPath());
      part = null;

      final long total = copied;
      this.updateProgress(index, count, name + " (" + total / 1_048_576 + " MB) done", 1.0f);
      Log.i(TAG, "Imported " + dest);
    } catch(final IOException | RuntimeException e) {
      Log.e(TAG, "ISO import failed", e);
      final String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
      this.updateProgress(index, count, "Import failed: " + msg, -1);
    } finally {
      if(part != null && !part.delete()) {
        Log.w(TAG, "Could not remove incomplete import " + part);
      }
    }
  }

  private boolean matchesPickedFile(final Uri uri, final File existing) throws IOException {
    try(final InputStream picked = this.activity.getContentResolver().openInputStream(uri);
        final DataInputStream saved = new DataInputStream(new FileInputStream(existing))) {
      if(picked == null) {
        throw new IOException("Could not open picked file");
      }
      final byte[] source = new byte[256 * 1024];
      final byte[] target = new byte[source.length];
      long remaining = existing.length();
      int read;
      while(!this.cancelImport && (read = picked.read(source)) >= 0) {
        if(read > remaining) {
          return false;
        }
        saved.readFully(target, 0, read);
        for(int i = 0; i < read; i++) {
          if(source[i] != target[i]) {
            return false;
          }
        }
        remaining -= read;
      }
      return !this.cancelImport && remaining == 0 && saved.read() == -1;
    }
  }

  private static boolean hasCompleteDiscVolume(final File part, final long bytes) throws IOException {
    if(bytes % IsoReader.SECTOR_SIZE != 0 || DiscImage.detect(part.toPath()).volumeId() == null) {
      return false;
    }
    // ISO 9660's volume space size counts logical blocks, one per raw PS1 sector.
    try(final RandomAccessFile disc = new RandomAccessFile(part, "r")) {
      disc.seek(16L * IsoReader.SECTOR_SIZE + IsoReader.USER_DATA_OFFSET + 80);
      final long sectors = Integer.toUnsignedLong(Integer.reverseBytes(disc.readInt()));
      return sectors > 16 && sectors <= bytes / IsoReader.SECTOR_SIZE;
    }
  }

  private File uniqueName(final File dir, final String name) {
    final int dot = name.lastIndexOf('.');
    final String base = dot > 0 ? name.substring(0, dot) : name;
    final String ext = dot > 0 ? name.substring(dot) : "";

    for(int i = 1; ; i++) {
      final File candidate = new File(dir, base + " (" + i + ")" + ext);
      if(!candidate.exists()) {
        return candidate;
      }
    }
  }

  private void updateProgress(final int index, final int count, final String text, final float frac) {
    this.post(() -> {
      this.progressText.setText("File " + index + "/" + count + ": " + text);
      if(frac >= 0) {
        this.progressBar.setIndeterminate(false);
        this.progressBar.setProgress((int)(frac * 1000));
      } else {
        this.progressBar.setIndeterminate(true);
      }
    });
  }

  private void showImportUi(final boolean show) {
    this.post(() -> this.importPanel.setVisibility(show ? VISIBLE : GONE));
  }

  // ------------------------------------------------------------------
  // Disc scan
  // ------------------------------------------------------------------

  private void rescan() {
    if(this.scanExecutor.isShutdown() || !this.scanInFlight.compareAndSet(false, true)) {
      return;
    }

    final String prevSaveLocKey = this.saveLocKey;
    final String prevSaveLocPath = this.saveLocPath;
    final File filesDir = this.activity.getFilesDir();

    this.scanExecutor.execute(() -> {
      try {
        final boolean granted = AndroidEnv.hasSharedStorageAccess();
        final File sdRoot = AndroidEnv.sdCardRoot();
        final String saveLoc = AndroidEnv.saveLocation();
        final String key = saveLoc + "|" + granted + "|" + (sdRoot != null ? sdRoot.getAbsolutePath() : "-");
        final String resolvedSavePath = !key.equals(prevSaveLocKey) ? AndroidEnv.savesPath().toString() : prevSaveLocPath;

        final File[] discs = new File[4];
        final DiscImage.Info[] infos = new DiscImage.Info[4];
        final List<String> other = new ArrayList<>();
        int found = 0;
        final List<java.nio.file.Path> dirs = AndroidEnv.isoDirs();
        final Set<String> volumeIds = new HashSet<>();

        for(final File file : LanguageDiscs.files()) {
          final DiscImage.Info info = DiscImage.detect(file.toPath());
          final int slot = info.disc() - 1;

          if(info.volumeId() != null) {
            volumeIds.add(info.volumeId());
          }

          // Only language discs can be in a folder of their own
          if(info.kind() == DiscImage.Kind.LANGUAGE || !dirs.contains(file.getParentFile().toPath())) {
            continue;
          }

          if(info.kind() == DiscImage.Kind.US && slot >= 0 && (discs[slot] == null || infos[slot].kind() == DiscImage.Kind.OTHER_REGION)) {
            // A US disc displaces a wrong-region file claiming its slot
            if(discs[slot] != null) {
              other.add(discs[slot].getName());
            }
            discs[slot] = file;
            infos[slot] = info;
          } else if(info.kind() == DiscImage.Kind.OTHER_REGION && slot >= 0 && discs[slot] == null) {
            // Occupies the slot so the user sees which disc it is, but flags the region
            discs[slot] = file;
            infos[slot] = info;
          } else {
            other.add(file.getName());
          }
        }

        for(final DiscImage.Info info : infos) {
          if(info != null && info.kind() == DiscImage.Kind.US) {
            found++;
          }
        }

        // The same file can be visible in both scanned dirs (internal + public);
        // don't list names already claimed by a disc slot as unrecognized.
        other.removeIf(name -> {
          for(final File disc : discs) {
            if(disc != null && disc.getName().equals(name)) {
              return true;
            }
          }
          return false;
        });

        final long neededLanguageSpace = LanguageDiscs.neededSpace(volumeIds);
        final boolean unpacked = AndroidEnv.gameUnpacked();
        final boolean hdDownloadIdle = HdArtService.download() == null;
        final boolean scannedHdInstalled = hdDownloadIdle && HdArtService.installed();
        final long scannedHdSaved = hdDownloadIdle && !scannedHdInstalled
          ? new HdArtDownload(HdArtService.source(), filesDir).done()
          : 0;
        final long availBytes = new StatFs(filesDir.getAbsolutePath()).getAvailableBytes();
        final int finalFound = found;

        this.post(() -> {
          if(!this.isAttachedToWindow()) {
            return;
          }

          if(granted != this.storageGranted) {
            this.storageGranted = granted;
            this.updateStorageCard();
          }
          this.saveLocKey = key;
          this.saveLocPath = resolvedSavePath;
          this.applySaveLocationCardText(saveLoc, sdRoot);

          this.discsFound = finalFound;
          this.languageSpace = neededLanguageSpace;
          for(final LanguageCard card : this.languageCards) {
            this.updateLanguageCard(card, volumeIds);
          }

          if(hdDownloadIdle) {
            this.hdInstalled = scannedHdInstalled;
            this.hdSaved = scannedHdSaved;
          }
          String spaceText = "Free space: " + HdArtService.gb(availBytes) + " GB.";
          if(!unpacked) {
            spaceText += " The game needs about " + HdArtService.gb(this.discSpace() + GAME_DATA_SIZE + this.languageSpace) + " GB.";
          }
          if(!this.hdInstalled) {
            final HdArtDownload download = HdArtService.download();
            final long done = download != null ? download.done() : this.hdSaved;
            spaceText += " HD art needs " + (done > 0 ? "another " : "") + HdArtService.gb(HdArtService.source().total() - done) + " GB, if you want it.";
          }
          this.freeSpace.setText(spaceText);

          for(int i = 0; i < 4; i++) {
            final DiscCard card = this.discCards[i];
            if(discs[i] == null) {
              card.badge.setTextColor(COLOUR_DIM);
              card.sub.setText("Not provided — tap to choose");
              card.sub.setTextColor(COLOUR_DIM);
            } else if(infos[i].kind() == DiscImage.Kind.US) {
              card.badge.setTextColor(COLOUR_OK);
              card.sub.setText(discs[i].getName());
              card.sub.setTextColor(COLOUR_DIM);
            } else {
              card.badge.setTextColor(COLOUR_ERR);
              card.sub.setText(discs[i].getName() + " — wrong region (" + infos[i].region() + ")");
              card.sub.setTextColor(COLOUR_ERR);
            }
          }

          if(other.isEmpty()) {
            this.unrecognized.setVisibility(GONE);
          } else {
            this.unrecognized.setText("Unrecognized files: " + String.join(", ", other));
            this.unrecognized.setVisibility(VISIBLE);
          }

          this.startButton.setText(finalFound == 4 || unpacked ? "Start" : "Continue anyway");
        });
      } finally {
        this.scanInFlight.set(false);
      }
    });
  }

  private void applySaveLocationCardText(final String saveLoc, final File root) {
    if(this.saveLocSub == null) {
      return;
    }
    final String name = switch(saveLoc) {
      case "internal" -> "internal app storage";
      case "sd" -> "the SD card";
      case "documents" -> "shared storage";
      default -> "automatic";
    };
    // An unavailable SD falls back to the default root — say so rather
    // than showing a path that doesn't match the chosen name.
    final String note = "sd".equals(saveLoc)
      && (root == null || !this.saveLocPath.startsWith(root.getAbsolutePath()))
      ? " (SD unavailable — using fallback)" : "";
    this.saveLocSub.setText("Saves go to " + name + note + " (" + this.saveLocPath + "). Applies on next launch; existing saves are not moved.");
  }

  private void updateSaveLocationCard() {
    if(this.saveLocSub == null) {
      return;
    }
    this.saveLocKey = null;
    this.rescan();
  }

  /** Radio picker for where saves live. SD/Documents entries only appear
   *  when usable — Documents needs the shared-storage grant, SD needs a
   *  writable removable volume. */
  private void pickSaveLocation() {
    final List<String> labels = new ArrayList<>();
    final List<String> values = new ArrayList<>();
    labels.add("Automatic (recommended)");
    values.add("auto");
    labels.add("Internal app storage — private, removed on uninstall");
    values.add("internal");
    if(this.storageGranted) {
      labels.add("Shared storage — " + AndroidEnv.PUBLIC_SAVES_DIR.getAbsolutePath());
      values.add("documents");
    }
    final File sd = AndroidEnv.sdSavesTarget();
    if(sd != null) {
      labels.add("SD card — " + sd.getAbsolutePath());
      values.add("sd");
    }

    int checked = values.indexOf(AndroidEnv.saveLocation());
    if(checked < 0) {
      checked = 0;
    }

    new AlertDialog.Builder(this.activity, android.R.style.Theme_Material_Dialog_Alert)
      .setTitle("Save location")
      .setSingleChoiceItems(labels.toArray(new String[0]), checked, (d, w) -> {
        AndroidEnv.setSaveLocation(values.get(w));
        d.dismiss();
        this.saveLocKey = null;
        this.updateSaveLocationCard();
      })
      .setNegativeButton("Cancel", null)
      .show();
  }

  private void updateGameDataCard() {
    if(this.gameDataSub == null) {
      return;
    }
    final boolean sd = "sd".equals(AndroidEnv.gameDataLocation()) && AndroidEnv.dataRootFor("sd") != null;
    final File root = AndroidEnv.gameDataRoot();
    final String note = "sd".equals(AndroidEnv.gameDataLocation()) && !sd
      ? " (SD unavailable — using internal)" : "";
    this.gameDataSub.setText("Game files go to " + (sd ? "the SD card" : "internal app storage") + note
      + " (" + new File(root, "files").getAbsolutePath() + "). ~3 GB. "
      + "Applies on next launch; existing files are moved automatically.");
  }

  /** Radio picker for where the unpacked files/ tree lives. Internal is
   *  always offered; SD only while a removable volume is mounted. A change
   *  flags a verified move of the tree at the next launch. */
  private void pickGameDataLocation() {
    final List<String> labels = new ArrayList<>();
    final List<String> values = new ArrayList<>();
    labels.add("Internal app storage — private, removed on uninstall");
    values.add("internal");
    final File sd = AndroidEnv.dataRootFor("sd");
    if(sd != null) {
      labels.add("SD card — " + sd.getAbsolutePath());
      values.add("sd");
    }

    int checked = values.indexOf("sd".equals(AndroidEnv.gameDataLocation()) ? "sd" : "internal");
    if(checked < 0) {
      checked = 0;
    }

    new AlertDialog.Builder(this.activity, android.R.style.Theme_Material_Dialog_Alert)
      .setTitle("Game data location")
      .setSingleChoiceItems(labels.toArray(new String[0]), checked, (d, w) -> {
        AndroidEnv.setGameDataLocation(values.get(w));
        d.dismiss();
        this.updateGameDataCard();
      })
      .setNegativeButton("Cancel", null)
      .show();
  }

  private int dp(final int value) {
    return (int)(value * this.getResources().getDisplayMetrics().density);
  }
}
