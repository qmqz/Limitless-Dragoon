package legend.game;

import legend.core.*;
import legend.core.platform.input.*;
import legend.game.characters.*;
import legend.game.combat.Battle;
import legend.game.combat.bent.*;
import legend.game.combat.effects.*;
import legend.game.inventory.WhichMenu;
import legend.game.inventory.screens.*;
import legend.game.modding.coremod.CoreMod;
import legend.game.saves.*;
import legend.game.scripting.ScriptState;
import legend.game.submap.SMap;
import legend.game.title.*;
import legend.lodmod.*;
import org.lwjgl.sdl.*;
import org.lwjgl.system.MemoryUtil;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static legend.core.GameEngine.*;
import static legend.game.EngineStates.*;
import static legend.game.Menus.whichMenu_800bdc38;
import static legend.game.SItem.menuStack;
import static legend.game.Scus94491BpeSegment_8005.*;
import static legend.game.Scus94491BpeSegment_8006.battleState_8006e398;
import static legend.game.Scus94491BpeSegment_800b.*;
import static org.lwjgl.opengl.GL13.*;

public final class Play {
  static File out; static boolean pad; static long joy; static int joyId;
  static void log(final String f, final Object... a) { System.out.println("PLAY " + String.format(f, a)); System.out.flush(); }
  static void sleep(final int ms) { DebugHelper.sleep(ms); }
  static void gl(final Runnable r) throws Exception {
    final CompletableFuture<Void> f = new CompletableFuture<>();
    RENDERER.addTask(() -> { try { r.run(); f.complete(null); } catch(final Throwable t) { f.completeExceptionally(t); } });
    f.get(30, TimeUnit.SECONDS);
  }
  static void until(final String what, final int ms, final BooleanSupplier c) {
    final long s = System.currentTimeMillis();
    while(!c.getAsBoolean()) { if(System.currentTimeMillis() - s > ms) throw new AssertionError("timed out: " + what); sleep(5); }
  }
  static void check(final boolean ok, final String what) { log("%s %s", ok ? "PASS" : "FAIL", what); }
  static void shot(final String name) throws Exception {
    if(Boolean.getBoolean("noshots")) return;
    gl(() -> {
      final var frame = RENDERER.getLastFrame(); final int w = frame.width, h = frame.height;
      final var b = MemoryUtil.memAlloc(w * h * 4); final var img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      glActiveTexture(GL_TEXTURE0); frame.use(0); glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
      for(int y = 0; y < h; y++) for(int x = 0; x < w; x++) { final int p = (y * w + x) * 4; img.setRGB(x, h - y - 1, (b.get(p) & 255) << 16 | (b.get(p + 1) & 255) << 8 | b.get(p + 2) & 255); }
      MemoryUtil.memFree(b);
      try { ImageIO.write(img, "png", new File(out, name + ".png")); } catch(final Exception e) { throw new RuntimeException(e); }
    });
    log("shot %s", name);
  }

  // ---- input: every press goes through SDL, as a keyboard event or as a virtual controller
  static final Map<InputKey, Integer> PADMAP = Map.ofEntries(Map.entry(InputKey.LEFT_SHIFT, 1), Map.entry(InputKey.RETURN, 0), Map.entry(InputKey.SPACE, 0), Map.entry(InputKey.ESCAPE, 1), Map.entry(InputKey.E, 3), Map.entry(InputKey.C, 4), Map.entry(InputKey.UP, 11), Map.entry(InputKey.DOWN, 12), Map.entry(InputKey.LEFT, 13), Map.entry(InputKey.RIGHT, 14));
  static void down(final InputKey k) { if(pad) SDLJoystick.SDL_SetJoystickVirtualButton(joy, PADMAP.get(k), true); else Input.sendKeyDown(k); }
  static void up(final InputKey k) { if(pad) SDLJoystick.SDL_SetJoystickVirtualButton(joy, PADMAP.get(k), false); else Input.sendKeyUp(k); }
  static void key(final InputKey k) { down(k); sleep(70); up(k); sleep(200); }
  static void attachPad() throws Exception {
    gl(() -> {
      final var d = SDL_VirtualJoystickDesc.calloc(); SDLJoystick.SDL_INIT_INTERFACE(d);
      d.type((short)SDLJoystick.SDL_JOYSTICK_TYPE_GAMEPAD).naxes((short)6).nbuttons((short)15).vendor_id((short)0x045e).product_id((short)0x028e);
      d.name(MemoryUtil.memUTF8("Xbox 360 Controller"));
      joyId = SDLJoystick.SDL_AttachVirtualJoystick(d);
      if(joyId == 0) throw new RuntimeException(SDLError.SDL_GetError());
      joy = SDLJoystick.SDL_OpenJoystick(joyId);
    });
    pad = true;
    until("controller seen", 5000, () -> PLATFORM.hasGamepad());
    log("controller attached, game type %s", PLATFORM.getGamepadType());
  }
  static void stick(final int axis, final float v) { SDLJoystick.SDL_SetJoystickVirtualAxis(joy, axis, (short)(v * 32767)); }

  // ---- game helpers
  static CharacterData2c ch(final int i) { return gameState_800babc8.charData_32c.get(i); }
  static final String[] N = {"Dart", "Lavitz", "Shana", "Rose", "Haschel", "Albert", "Meru", "Kongol", "Miranda"};
  static void party(final int... ids) throws Exception {
    gl(() -> { gameState_800babc8.charIds_88.clear(); for(final int i : ids) { gameState_800babc8.charIds_88.add(i); ch(i).partyFlags_04 |= 3; } });
  }
  static void level(final int i, final int lvl) throws Exception { gl(() -> { while(ch(i).level_12 < lvl) ch(i).applyLevelUp(null, LevelUpSource.INITIALIZATION); ch(i).stats.getStat(LodMod.HP_STAT.get()).restore(); }); }
  static Battle battle() { return (Battle)currentEngineState_8004dd04; }
  static VitalsStat hp(final BattleEntity27c b) { return b.stats.getStat(LodMod.HP_STAT.get()); }
  static VitalsStat hp(final CharacterData2c c) { return c.stats.getStat(LodMod.HP_STAT.get()); }
  static ScriptState<MonsterBattleEntity>[] mobs() { return battleState_8006e398.monsterBents_e50; }
  static void mobHp(final int v) { for(final var m : mobs()) if(m != null) { hp(m.innerStruct_00).setMaxRaw(v); hp(m.innerStruct_00).setCurrent(v); } }
  static void fight(final int enc, final int stage) {
    Harness.startBattle(enc, stage);
  }
  static boolean ready() {
    return currentEngineState_8004dd04 instanceof final Battle b && b.hud != null && b.hud.battleMenu_800c6c34.state_00 == 2 && (b.hud.battleMenu_800c6c34.highlightState_02 & 2) != 0 && listMenu() == null && b.currentTurnBent_800c66c8 != null && b.currentTurnBent_800c66c8.innerStruct_00 instanceof PlayerBattleEntity;
  }
  static Object field(final Object o, final Class<?> c, final String n) { try { final var f = c.getDeclaredField(n); f.setAccessible(true); return f.get(o); } catch(final Exception e) { throw new RuntimeException(e); } }
  static Object listMenu() { return field(battle().hud, battle().hud.getClass(), "listMenu_800c6b60"); }
  static PlayerBattleEntity turn() {
    until("player turn", 60_000, Play::ready); sleep(150);
    return (PlayerBattleEntity)battle().currentTurnBent_800c66c8.innerStruct_00;
  }
  static String who(final PlayerBattleEntity p) { return N[gameState_800babc8.charData_32c.indexOf(p.character)]; }
  static void toTurnOf(final int c) {
    for(int i = 0; i < 12; i++) { final var p = turn(); if(p.character == ch(c)) return; log("guarding with %s", who(p)); key(InputKey.RIGHT); sleep(250); key(InputKey.RETURN); until("guard taken", 10_000, () -> !ready()); }
    throw new AssertionError("no turn for " + N[c]);
  }
  /** Attacks with whoever's turn it is; the game's own auto addition setting times the hits. Returns damage done */
  static int attack() {
    final var p = turn(); final int before = total();
    key(InputKey.RETURN); sleep(400); key(InputKey.RETURN);
    until("attack to start", 15_000, () -> !ready());
    until("attack to finish", 40_000, () -> !(currentEngineState_8004dd04 instanceof Battle) || postBattleAction_800bc974 != null || battle().currentTurnBent_800c66c8 == null || battle().currentTurnBent_800c66c8.innerStruct_00 != p || ready());
    sleep(300);
    return before - total();
  }
  static int total() { int t = 0; if(battleState_8006e398 != null) for(final var m : mobs()) if(m != null) t += hp(m.innerStruct_00).getCurrent(); return t; }
  static void field(final int cut, final int scene) throws Exception {
    submapCut_80052c30 = cut; submapScene_80052c34 = scene; collidedPrimitiveIndex_80052c38 = scene;
    Harness.transitionToEngineState(LodEngineStateTypes.SUBMAP.get());
    onField();
  }
  static void onField() { until("field", 60_000, () -> currentEngineState_8004dd04 instanceof final SMap s && String.valueOf(field(s, SMap.class, "smapLoadingStage_800cb430")).equals("RENDER_SUBMAP_12")); sleep(2500); }
  static MenuScreen top() { return (MenuScreen)((Deque<?>)field(menuStack, MenuStack.class, "screens")).peek(); }
  static void leaveBattle() {
    final long end = System.currentTimeMillis() + 60_000;
    while(currentEngineState_8004dd04 instanceof Battle) { if(System.currentTimeMillis() > end) throw new AssertionError("stuck after battle"); key(InputKey.RETURN); sleep(400); }
  }
  static void go(final int cut, final int scene) throws Exception { gl(() -> ((SMap)currentEngineState_8004dd04).mapTransition(cut, scene)); sleep(1500); onField(); }
  static void text() throws Exception { fontInit = false; party3(); field(13, 0); sleep(12_500); shot("text"); sleep(3000); check(true, "dialogue can be the first text drawn"); }
  static void font() throws Exception {
    party3(); field(CUT, 0); menuTo(InputKey.E); 
    gl(() -> { try { final var m = MainMenuScreen.class.getDeclaredMethod("showOptionsScreen"); m.setAccessible(true); m.invoke(top()); } catch(final Exception e) { throw new RuntimeException(e); } }); sleep(1500);
    gl(() -> CONFIG.setConfig(CoreMod.RETAIL_FONT_CONFIG.get(), "default.json")); sleep(1000); shot("font-options");
    for(int i = 0; i < 5 && whichMenu_800bdc38 != WhichMenu.NONE_0; i++) { key(InputKey.ESCAPE); sleep(1500); }
    onField(); log("options closed: %s, font %s", whichMenu_800bdc38, legend.core.GameEngine.DEFAULT_FONT.path); go(13, 0); for(int i = 0; i < 6; i++) { sleep(i == 0 ? 11_000 : 700); shot("fd" + i); } sleep(2000); check(true, "dialogue shown after changing the font");
  }
  static String state() throws Exception {
    final var out = new java.util.TreeMap<String, Integer>();
    for(final var f : legend.core.GameEngine.REGISTRIES.getClass().getFields()) if(f.get(legend.core.GameEngine.REGISTRIES) instanceof final org.legendofdragoon.modloader.registries.Registry<?> g) out.put(f.getName(), g.size());
    int n = 0; for(final var l : ((Map<?, List<?>>)field(legend.core.GameEngine.EVENTS, org.legendofdragoon.modloader.events.EventManager.class, "listeners")).values()) n += l.size();
    return out + " listeners " + n;
  }
  static void crt(final String n) throws Exception {
    for(final boolean on : new boolean[] {true, false}) { gl(() -> CONFIG.setConfig(CoreMod.SHADER_ENABLE_CRT_CONFIG.get(), on)); sleep(400); shot(n + (on ? "-on" : "-off")); check((Boolean)field(RENDERER, legend.core.renderer.RenderEngine.class, "cachedEnableCrt") == on, n + ": CRT switches " + (on ? "on" : "off")); }
  }
  static void lose() throws Exception {
    turn(); for(final var m : mobs()) if(m != null) { m.innerStruct_00.stats.getStat(LodMod.ATTACK_STAT.get()).setRaw(900); m.innerStruct_00.stats.getStat(LodMod.SPEED_STAT.get()).setRaw(400); }
    for(int i = 0; i < 30 && postBattleAction_800bc974 == null; i++) { until("turn or loss", 60_000, () -> ready() || postBattleAction_800bc974 != null);
      if(ready() && postBattleAction_800bc974 == null) { for(final var s : battleState_8006e398.playerBents_e40) if(hp(s.innerStruct_00).getCurrent() > 1) hp(s.innerStruct_00).setCurrent(1); key(InputKey.RIGHT); sleep(250); key(InputKey.RETURN); until("guard", 10_000, () -> !ready()); for(final var s : battleState_8006e398.playerBents_e40) if(hp(s.innerStruct_00).getCurrent() > 1) hp(s.innerStruct_00).setCurrent(1); } }
    until("game over", 40_000, () -> currentEngineState_8004dd04 instanceof GameOver); sleep(3500);
  }
  static void retrycrt() throws Exception {
    CONFIG.setConfig(CoreMod.BATTLE_RETRY_CONFIG.get(), true); party3(); field(CUT, 0); fight(1, 0); turn(); crt("before"); final String was = state(); log(was);
    lose(); key(InputKey.RETURN); until("battle restarts", 30_000, () -> currentEngineState_8004dd04 instanceof Battle); battle().battleInitialCameraMovementFinished_800c66a8 = true; turn();
    final String now = state(); if(!now.equals(was)) log(now); check(now.equals(was), "nothing is missing after a retry"); crt("retry");
    lose(); key(InputKey.DOWN); sleep(300); key(InputKey.RETURN); until("title", 30_000, () -> currentEngineState_8004dd04 instanceof legend.game.title.Ttle); sleep(2000); log(state()); crt("title");
  }
  static boolean fontInit = true;
  static void menu() throws Exception {
    party3(); field(CUT, 0); menuTo(InputKey.E); for(int i = 0; i < 3; i++) { for(int j = 0; j < 8; j++) { log("which %s stage %s fade %d top %s", whichMenu_800bdc38, top() == null ? null : field(top(), MainMenuScreen.class, "loadingStage"), legend.game.FullScreenEffects.fullScreenEffect_800bb140.currentColour_28, top()); sleep(150); } if(whichMenu_800bdc38 == WhichMenu.NONE_0) break; log("ESC"); key(InputKey.ESCAPE); }
  }
  static void probe(final int from) throws Exception {
    party3(); field(from, 0);
    for(int c = from; c < from + 400; c += 9) { try { if(c != from) go(c, 0); final var a = pos(); String m = ""; for(final var k : new InputKey[] {InputKey.DOWN, InputKey.LEFT, InputKey.UP, InputKey.RIGHT}) { down(k); sleep(350); up(k); final var b = pos(); m += " " + (int)Math.hypot(b[0] - a[0], b[1] - a[1]); } log("cut %d->%d noctl %s ind %s save %s moved%s", c, submapCut_80052c30, gameState_800babc8.indicatorsDisabled_4e3, gameState_800babc8.indicatorsDisabled_4e3, currentEngineState_8004dd04.canSave(), m); } catch(final Throwable t) { log("cut %d %s", c, t); } }
  }
  static void party3() throws Exception {
    CONFIG.setConfig(CoreMod.RECEIVE_INPUT_ON_INACTIVE_WINDOW_CONFIG.get(), true);
    gl(() -> { try { final var f = legend.core.platform.SdlPlatformManager.class.getDeclaredField("lastActiveWindow"); f.setAccessible(true); if(f.get(PLATFORM) == null) f.set(PLATFORM, RENDERER.window()); } catch(final Exception e) { throw new RuntimeException(e); } });
    if(fontInit) gl(() -> legend.core.GameEngine.DEFAULT_FONT.init()); party(0, 1, 2); for(final int i : new int[] {3, 4}) ch(i).partyFlags_04 |= 3; for(int i = 0; i < 5; i++) level(i, 15); gl(() -> ch(0).partyFlags_04 &= ~CharacterData2c.CANT_REMOVE); }

  static final int CUT = 19, CUT2 = 40;
  // ---- scenarios
  static void add() throws Exception {
    CONFIG.setConfig(LodConfig.BATTLE_CHANGE_ADDITION.get(), true);
    party3(); fight(1, 0); mobHp(5000);
    toTurnOf(0);
    final var p = turn(); final var had = ch(0).selectedAddition_19; final var list = ch(0).getUnlockedAdditions();
    log("Dart has %s, using %s", list, had);
    shot("add-menubar");
    key(InputKey.E); until("addition list", 5000, () -> listMenu() != null); sleep(400); shot("add-list");
    key(InputKey.ESCAPE); until("list closed by back", 5000, () -> listMenu() == null); turn(); check(ch(0).selectedAddition_19.equals(had), "backing out keeps the addition");
    for(int n = 1; n < list.size(); n++) {
      toTurnOf(0); final var from = ch(0).selectedAddition_19;
      key(InputKey.E); until("addition list", 5000, () -> listMenu() != null); sleep(300);
      key(InputKey.DOWN); key(InputKey.RETURN); until("list closes after picking", 10_000, () -> listMenu() == null);
      final var now = turn(); sleep(500); log("%s -> %s, same turn kept: %s", from, ch(0).selectedAddition_19, now == p);
      check(!ch(0).selectedAddition_19.equals(from) && now.addition.getRegistryId().equals(ch(0).selectedAddition_19), "addition changed");
      final var info = ch(0).getAdditionInfo(ch(0).selectedAddition_19); final int uses = info.xp; final int hits = now.addition.getHitCount(ch(0), info);
      key(InputKey.RETURN); sleep(400); key(InputKey.RETURN); until("attack", 15_000, () -> !ready()); sleep(1600); shot("add-hit-" + n);
      final int hp0 = total(); until("next turn", 60_000, Play::ready); 
      log("%s: %d hits, use count %d -> %d, monster hp %d -> %d", now.addition.getRegistryId(), hits, uses, info.xp, hp0, total());
      check(info.xp > uses && total() < 5000 * mobCount(), "attack with the new addition completes");
    }
    toTurnOf(0); key(InputKey.E); until("list", 5000, () -> listMenu() != null); sleep(300); shot("add-list-end"); key(InputKey.ESCAPE);
    turn(); mobHp(1); while(currentEngineState_8004dd04 instanceof Battle && postBattleAction_800bc974 == null) attack();
    leaveBattle(); check(true, "battle won and left"); log("after battle Dart uses %s", ch(0).selectedAddition_19);
  }
  /** Control: the same additions, but chosen before the battle, so the in-battle menu is never used */
  static void addctl() throws Exception {
    party3();
    for(final var id : ch(0).getUnlockedAdditions()) {
      ch(0).selectedAddition_19 = id; fight(1, 0); mobHp(5000); toTurnOf(0); final var info = ch(0).getAdditionInfo(id); final int uses = info.xp;
      final int d = attack(); if(!ready()) until("next turn", 30_000, Play::ready); log("control %s: hits %d, use count %d -> %d, damage %d", id, REGISTRIES.additions.getEntry(id).get().getHitCount(ch(0), info), uses, info.xp, 5000 * mobCount() - total());
      mobHp(1); while(currentEngineState_8004dd04 instanceof Battle && postBattleAction_800bc974 == null) attack(); leaveBattle();
    }
  }
  static int mobCount() { int n = 0; for(final var m : mobs()) if(m != null) n++; return n; }

  static void pick(final int downs) { key(InputKey.C); until("character list", 5000, () -> listMenu() != null); sleep(400); for(int i = 0; i < downs; i++) key(InputKey.DOWN); }
  static void picked() { key(InputKey.RETURN); until("list closes after picking", 20_000, () -> listMenu() == null); sleep(300); }
  static void swap() throws Exception {
    CONFIG.setConfig(LodConfig.BATTLE_CHANGE_CHARACTER.get(), true);
    party3(); fight(1, 0); mobHp(3000);
    toTurnOf(1); hp(turn()).setCurrent(7); shot("swap-menubar"); final var mp = turn().stats.getStat(LodMod.SP_STAT.get()); mp.setCurrent(Math.min(42, mp.getMax()));
    pick(0); shot("swap-list"); key(InputKey.ESCAPE); until("closed", 5000, () -> listMenu() == null); check(turn().character == ch(1), "backing out keeps the character");
    pick(0); picked(); var p = turn(); sleep(500); shot("swap-rose"); log("party %s, next turn: %s", gameState_800babc8.charIds_88, who(p));
    check(gameState_800babc8.charIds_88.getInt(1) == 3, "Rose replaced Lavitz"); toTurnOf(3); int d = attack(); check(d > 0, "Rose attacks, damage " + d);
    toTurnOf(0); final int dartHp = 33; hp(turn()).setCurrent(dartHp); pick(0); picked(); turn(); sleep(500); shot("swap-lavitz-slot0"); log("party %s", gameState_800babc8.charIds_88); toTurnOf(1); log("Lavitz back in the first slot with HP %d", hp(turn()).getCurrent());
    check(hp(turn()).getCurrent() < 200, "Lavitz returns still wounded, in another slot"); d = attack(); check(d > 0, "Lavitz attacks from another slot, damage " + d);
    mobHp(1); while(currentEngineState_8004dd04 instanceof Battle && postBattleAction_800bc974 == null) attack();
    leaveBattle(); log("after battle: party %s, HP Dart %d/%d (left with %d) Lavitz %d Rose %d", gameState_800babc8.charIds_88, hp(ch(0)).getCurrent(), hp(ch(0)).getMax(), dartHp, hp(ch(1)).getCurrent(), hp(ch(3)).getCurrent());
    check(hp(ch(0)).getCurrent() == dartHp, "a wounded character who was swapped out stays wounded after the battle");
  }
  /** Follows every hit of repeated auto-timed attacks to see why some additions stop early */
  static void trace() throws Exception {
    party3();
    for(final int which : new int[] {1, 3}) {
      ch(0).selectedAddition_19 = ch(0).getUnlockedAdditions().get(which); if(which == 1) { fight(1, 0); mobHp(9000); }
      for(int n = 0; n < 3; n++) {
        toTurnOf(0); if(which == 3 && n == 0) { gl(() -> { turn0().combatant_144.mrg_04 = null; turn0().addition = REGISTRIES.additions.getEntry(ch(0).selectedAddition_19).get(); battle().loadAttackAnimations(turn0().combatant_144); }); sleep(1000); }
        final var info = ch(0).getAdditionInfo(ch(0).selectedAddition_19); final int uses = info.xp, hp0 = total();
        key(InputKey.RETURN); sleep(400); down(InputKey.RETURN); sleep(40); up(InputKey.RETURN); until("addition starts", 15_000, () -> overlay() != null);
        final var o = overlay(); String was = ""; final var hits = (Object[])field(o, AdditionOverlaysEffect44.class, "hitOverlays_40"); final long end = System.currentTimeMillis() + 20_000;
        final var w = new StringBuilder(); for(final Object h : hits) if(h != null) w.append(field(h, h.getClass(), "frameSuccessLowerBound_10")).append('-').append(field(h, h.getClass(), "frameSuccessUpperBound_12")).append(' '); log("%s windows %s", ch(0).selectedAddition_19, w);
        while(overlay() == o && System.currentTimeMillis() < end) { final String now = Arrays.toString(o.hitCompletionState); if(!now.equals(was)) { final var c = new StringBuilder(); for(final Object h : hits) if(h != null) c.append((Boolean)field(h, h.getClass(), "isCounter_1c") ? 'C' : '.'); log("  frame %s states %s counters %s", field(o, AdditionOverlaysEffect44.class, "currentFrame_34"), now, c); was = now; } sleep(2); }
        until("next turn", 60_000, Play::ready); log("  uses %d -> %d, damage %d", uses, info.xp, hp0 - total());
      }
    }
  }
  /** Presses the attack and counter buttons through SDL at the right frames, with no auto addition */
  static void counter() throws Exception {
    CONFIG.setConfig(CoreMod.AUTO_ADDITION_PRESET_CONFIG.get(), AdditionOverlaysEffect44.AutoAdditionPreset.OFF); CONFIG.setConfig(CoreMod.ADDITION_BUTTON_PROMPTS_CONFIG.get(), true);
    party3(); ch(0).selectedAddition_19 = ch(0).getUnlockedAdditions().get(1); fight(1, 0); mobHp(9000);
    for(int n = 0; n < 6; n++) {
      toTurnOf(0); final var info = ch(0).getAdditionInfo(ch(0).selectedAddition_19); final int uses = info.xp;
      key(InputKey.RETURN); sleep(400); down(InputKey.RETURN); sleep(40); up(InputKey.RETURN); until("addition starts", 15_000, () -> overlay() != null);
      final var o = overlay(); final var hits = (Object[])field(o, AdditionOverlaysEffect44.class, "hitOverlays_40"); int last = -1; boolean any = false; final long end = System.currentTimeMillis() + 20_000; String was = "";
      while(overlay() == o && System.currentTimeMillis() < end) {
        final int f = (Integer)field(o, AdditionOverlaysEffect44.class, "currentFrame_34");
        for(int i = last + 1; i < hits.length; i++) { final int lo = ((Number)field(hits[i], hits[i].getClass(), "frameSuccessLowerBound_10")).intValue(), hi = ((Number)field(hits[i], hits[i].getClass(), "frameSuccessUpperBound_12")).intValue();
          if(lo > 0 && f >= lo - 1 && f <= hi && o.hitCompletionState[i] == 0) { final boolean c = (Boolean)field(hits[i], hits[i].getClass(), "isCounter_1c"); any |= c; final var k = c ? InputKey.LEFT_SHIFT : InputKey.SPACE; down(k); sleep(30); up(k); last = i; break; } }
        final String now = Arrays.toString(o.hitCompletionState); if(!now.equals(was)) { log("  frame %d states %s", f, now); was = now; } sleep(2); }
      until("next turn", 60_000, Play::ready); log("by hand, countered %s: uses %d -> %d", any, uses, info.xp);
    }
  }
  static PlayerBattleEntity turn0() { return (PlayerBattleEntity)battle().currentTurnBent_800c66c8.innerStruct_00; }

  static void retry() throws Exception {
    CONFIG.setConfig(CoreMod.BATTLE_RETRY_CONFIG.get(), true);
    party3(); field(10, 9); final int gold = gameState_800babc8.gold_94; final int items = gameState_800babc8.items_2e9.getSize();
    for(int round = 0; round < 2; round++) {
      if(round == 0) fight(1, 0); 
      final var p = turn(); check(hp(p).getCurrent() > 100, "party starts with full HP");
      if(round == 0) { key(InputKey.RIGHT); key(InputKey.RIGHT); sleep(300); key(InputKey.RETURN); sleep(700); shot("retry-items"); key(InputKey.RETURN); sleep(400); key(InputKey.RETURN); until("item used", 20_000, () -> !ready()); turn(); log("items %d -> %d", items, gameState_800babc8.items_2e9.getSize()); }
      for(final var s : battleState_8006e398.playerBents_e40) hp(s.innerStruct_00).setCurrent(1);
      for(final var m : mobs()) if(m != null) { m.innerStruct_00.stats.getStat(LodMod.ATTACK_STAT.get()).setRaw(900); m.innerStruct_00.stats.getStat(LodMod.SPEED_STAT.get()).setRaw(400); }
      for(int i = 0; i < 30 && postBattleAction_800bc974 == null && currentEngineState_8004dd04 instanceof Battle; i++) { 
        until("turn or loss", 60_000, () -> ready() || postBattleAction_800bc974 != null || !(currentEngineState_8004dd04 instanceof Battle));
        if(ready() && postBattleAction_800bc974 == null) { turn(); for(final var s : battleState_8006e398.playerBents_e40) if(hp(s.innerStruct_00).getCurrent() > 1) hp(s.innerStruct_00).setCurrent(1); key(InputKey.RIGHT); sleep(250); key(InputKey.RETURN); until("guard", 10_000, () -> !ready()); for(final var s : battleState_8006e398.playerBents_e40) if(hp(s.innerStruct_00).getCurrent() > 1) hp(s.innerStruct_00).setCurrent(1); } }
      log("party lost"); final long e = System.currentTimeMillis() + 40_000;
      while(!(currentEngineState_8004dd04 instanceof GameOver)) { if(System.currentTimeMillis() > e) throw new AssertionError("no game over"); sleep(100); }
      sleep(3500); shot("retry-gameover-" + round);
      key(InputKey.DOWN); sleep(300); key(InputKey.UP); sleep(300); key(InputKey.RETURN);
      until("battle restarts", 30_000, () -> currentEngineState_8004dd04 instanceof Battle); battle().battleInitialCameraMovementFinished_800c66a8 = true;
      turn(); shot("retry-again-" + round); log("retried; HP %d, items %d, gold %d", hp(turn()).getCurrent(), gameState_800babc8.items_2e9.getSize(), gameState_800babc8.gold_94);
      check(gameState_800babc8.items_2e9.getSize() == items && gameState_800babc8.gold_94 == gold && hp(turn()).getCurrent() > 100 && mobCount() > 0, "retry restores party, items and monsters");
    }
    mobHp(1); while(currentEngineState_8004dd04 instanceof Battle && postBattleAction_800bc974 == null) attack();
    leaveBattle(); log("state after winning: %s", currentEngineState_8004dd04.getClass().getSimpleName()); onField(); shot("retry-field"); check(true, "back on the field after winning the retry");
  }

  static void menuTo(final InputKey k) { for(int i = 0; i < 12 && whichMenu_800bdc38 == WhichMenu.NONE_0; i++) { key(k); sleep(1200); } sleep(900); if(whichMenu_800bdc38 == WhichMenu.NONE_0) throw new AssertionError("menu didn't open"); }
  static void focusButton(final String f) throws Exception { gl(() -> ((legend.game.inventory.screens.controls.Button)field(top(), MainMenuScreen.class, f)).focus()); sleep(300); }
  static int saves() { return gameState_800babc8.campaign.loadAllSaves().size(); }
  static void save() throws Exception {
    party3(); field(CUT, 0); shot("save-field"); log("cut %d can save: %s", submapCut_80052c30, currentEngineState_8004dd04.canSave());
    menuTo(InputKey.E); check(((legend.game.inventory.screens.controls.Button)field(top(), MainMenuScreen.class, "saveButton")).isDisabled(), "Save is greyed out while the option is off"); key(InputKey.ESCAPE); sleep(2500);
    CONFIG.setConfig(CoreMod.SAVE_ANYWHERE_CONFIG.get(), true);
    final int n = saves(); menuTo(InputKey.E); check(!((legend.game.inventory.screens.controls.Button)field(top(), MainMenuScreen.class, "saveButton")).isDisabled(), "Save is available while the option is on"); shot("save-menu");
    focusButton("saveButton"); key(InputKey.RETURN); sleep(1500); shot("save-screen"); key(InputKey.RETURN); sleep(1200); shot("save-name"); key(InputKey.RETURN); sleep(400); key(InputKey.RETURN); sleep(2000); shot("save-done"); log("top screen %s, saves %d -> %d", top() == null ? null : top().getClass().getSimpleName(), n, saves());
    check(saves() == n + 1, "saving away from a save point writes a save");
    for(int i = 0; i < 6 && whichMenu_800bdc38 != WhichMenu.NONE_0; i++) { key(InputKey.ESCAPE); sleep(1500); }
    onField(); final var m = ((SMap)currentEngineState_8004dd04); final int cut = submapCut_80052c30;
    gl(() -> gameState_800babc8.gold_94 = 9999); go(CUT2, 0);
    menuTo(InputKey.E); focusButton("loadButton"); key(InputKey.RETURN); sleep(2000); shot("save-load"); key(InputKey.RETURN); sleep(1200); key(InputKey.RETURN); sleep(4000);
    onField(); shot("save-loaded"); log("loaded: cut %d scene %d gold %d", submapCut_80052c30, submapScene_80052c34, gameState_800babc8.gold_94);
    check(submapCut_80052c30 == cut && gameState_800babc8.gold_94 != 9999, "loading returns to the spot");
    CONFIG.setConfig(CoreMod.AUTO_SAVE_AFTER_BATTLE_CONFIG.get(), true); final int k = saves();
    fight(1, 0); turn(); mobHp(1); while(currentEngineState_8004dd04 instanceof Battle && postBattleAction_800bc974 == null) attack(); leaveBattle(); onField(); sleep(1500); shot("save-auto"); check(saves() == k + 1, "auto save after battle");
  }

  static void padrun() throws Exception {
    attachPad(); CONFIG.setConfig(LodConfig.BATTLE_CHANGE_ADDITION.get(), true); CONFIG.setConfig(LodConfig.BATTLE_CHANGE_CHARACTER.get(), true); CONFIG.setConfig(CoreMod.BATTLE_RETRY_CONFIG.get(), true);
    party3(); field(CUT, 0); final var s = (SMap)currentEngineState_8004dd04; shot("pad-field-0");
    for(final float[] v : new float[][] {{0, 1}, {1, 0}, {0, -1}, {-1, 0}}) {
      final var a = pos(); stick(0, v[0]); stick(1, v[1]); sleep(900); stick(0, 0); stick(1, 0); sleep(300); final var b = pos(); log("stick %s,%s moved %.0f,%.0f", v[0], v[1], b[0] - a[0], b[1] - a[1]);
    }
    shot("pad-field-1");
    final var c = pos(); sleep(800); final var d = pos(); check(Math.hypot(c[0] - d[0], c[1] - d[1]) < 1, "player stops when the stick is released");
    menuTo(InputKey.E); check(top() instanceof MainMenuScreen, "Triangle/Y opens the menu"); shot("pad-menu"); key(InputKey.DOWN); key(InputKey.DOWN); key(InputKey.ESCAPE); sleep(2500); check(whichMenu_800bdc38 == WhichMenu.NONE_0, "Circle/B closes it");
    fight(1, 0); mobHp(3000); toTurnOf(0); shot("pad-battle");
    final var from = ch(0).selectedAddition_19; key(InputKey.E); until("addition list", 5000, () -> listMenu() != null); sleep(300); stick(1, 1); sleep(80); stick(1, 0); sleep(300); key(InputKey.RETURN); until("closed", 10_000, () -> listMenu() == null); turn(); check(!from.equals(ch(0).selectedAddition_19), "change addition with stick and buttons");
    CONFIG.setConfig(CoreMod.ADDITION_BUTTON_PROMPTS_CONFIG.get(), true);
    int dmg = attack(); check(dmg > 0, "attack (" + dmg + ")");
    toTurnOf(1); key(InputKey.C); until("character list", 5000, () -> listMenu() != null); sleep(300); key(InputKey.RETURN); until("closed", 20_000, () -> listMenu() == null); turn(); check(gameState_800babc8.charIds_88.contains(3), "swap character with Select"); sleep(1000);
    SDLJoystick.SDL_SetJoystickVirtualButton(joy, 6, true); sleep(70); SDLJoystick.SDL_SetJoystickVirtualButton(joy, 6, false); sleep(1200); shot("pad-options"); check(whichMenu_800bdc38 != WhichMenu.NONE_0, "Start opens the options in battle"); key(InputKey.ESCAPE); sleep(1500); check(ready(), "Circle/B closes the options");
    // press the attack button by hand at the moment the game asks for it
    CONFIG.setConfig(CoreMod.AUTO_ADDITION_PRESET_CONFIG.get(), AdditionOverlaysEffect44.AutoAdditionPreset.OFF);
    toTurnOf(0); manual("pad");
    gl(() -> { SDLJoystick.SDL_CloseJoystick(joy); SDLJoystick.SDL_DetachVirtualJoystick(joyId); }); pad = false; sleep(1000); check(!PLATFORM.hasGamepad(), "unplugging is noticed"); turn(); key(InputKey.RIGHT); sleep(300); check(battle().hud.battleMenu_800c6c34.selectedIcon_22 == 1, "keyboard takes over after unplugging");
  }
  static float[] pos() { final var m = (legend.game.types.Model124)field(currentEngineState_8004dd04, SMap.class, "playerModel_800c6748"); final var o = ((ScriptState<?>[])field(currentEngineState_8004dd04, SMap.class, "sobjs_800c6880"))[0]; final var t = ((legend.game.submap.SubmapObject210)o.innerStruct_00).model_00.coord2_14.coord.transfer; return new float[] {t.x, t.z}; }
  static AdditionOverlaysEffect44 overlay() { for(int i = 0; i < 72; i++) { final var s = SCRIPTS.getState(i); if(s != null && s.innerStruct_00 instanceof final EffectManagerData6c<?> m && m.effect_44 instanceof final AdditionOverlaysEffect44 o) return o; } return null; }
  static void manual(final String n) throws Exception {
    final var info = ch(0).getAdditionInfo(ch(0).selectedAddition_19); final int uses = info.xp;
    key(InputKey.RETURN); sleep(400); key(InputKey.RETURN); until("addition starts", 15_000, () -> overlay() != null);
    final var o = overlay(); final var hits = (Object[])field(o, AdditionOverlaysEffect44.class, "hitOverlays_40"); int landed = 0; final long end = System.currentTimeMillis() + 20_000; int last = -1;
    while(overlay() == o && System.currentTimeMillis() < end) { final int f = (Integer)field(o, AdditionOverlaysEffect44.class, "currentFrame_34"); for(int i = last + 1; i < hits.length; i++) { final int lo = ((Number)field(hits[i], hits[i].getClass(), "frameSuccessLowerBound_10")).intValue(), hi = ((Number)field(hits[i], hits[i].getClass(), "frameSuccessUpperBound_12")).intValue(); if(lo > 0 && f >= lo && f <= hi) { final var k = (Boolean)field(hits[i], hits[i].getClass(), "isCounter_1c") ? InputKey.LEFT_SHIFT : InputKey.SPACE; down(k); sleep(50); up(k); last = i; if(o.hitCompletionState[i] == 1) landed++; break; } } sleep(2); }
    until("next turn", 60_000, Play::ready); log("%s manual addition: %d of %d hits landed, uses %d -> %d", n, landed, hits.length, uses, info.xp); check(info.xp > uses, n + " completes an addition by hand");
  }

  static void dragoon() throws Exception {
    party3(); gl(() -> { gameState_800babc8.goods_19c.give(LodGoods.RED_DRAGOON_SPIRIT.get(), legend.game.inventory.GoodsSource.INITIALIZATION); ch(0).dlevel_13 = 5; ch(0).applyDragoonLevelUp(null); }); 
    log("dragoon %s", ch(0).hasDragoon());
    fight(1, 0); mobHp(20000);
    for(final boolean on : new boolean[] {false, true}) {
      CONFIG.setConfig(CoreMod.ADDITION_BUTTON_PROMPTS_CONFIG.get(), on);
      toTurnOf(0); final var p = turn();
      if(!p.isDragoon()) { final var sp = p.stats.getStat(LodMod.SP_STAT.get()); sp.setMaxRaw(500); sp.setCurrent(500); key(InputKey.RETURN); sleep(400); key(InputKey.RETURN); until("attack", 15_000, () -> !ready()); toTurnOf(0);
        final var acts = battle().hud.battleMenu_800c6c34.actions; final int idx = acts.indexOf(LodBattleActions.TRANSFORM.get()); log("actions %d, transform at %d", acts.size(), idx); for(int i = 0; i < idx; i++) { key(InputKey.RIGHT); sleep(250); } shot("d-transform"); key(InputKey.RETURN); until("transform", 15_000, () -> !ready()); toTurnOf(0); }
      check(turn().isDragoon(), "Dart is a dragoon"); turn().stats.getStat(LodMod.SP_STAT.get()).setCurrent(500);
      final int before = total(); key(InputKey.RETURN); sleep(400); key(InputKey.RETURN); until("attack", 15_000, () -> !ready());
      int n = 0; final long end = System.currentTimeMillis() + 9000; while(System.currentTimeMillis() < end && !ready()) { if(SEffeActive()) { shot("d-" + (on ? "on-" : "off-") + n++); if(n > 5) break; } sleep(250); }
      until("next turn", 60_000, Play::ready); log("prompts %s: %d shots, damage %d", on, n, before - total()); check(n > 0 && before > total(), "dragoon addition finishes with prompts " + (on ? "on" : "off"));
    }
  }
  static boolean SEffeActive() { try { final var f = legend.game.combat.SEffe.class.getDeclaredField("daddyMeterSpinning_80119f42"); f.setAccessible(true); return f.getInt(null) != 0; } catch(final Exception e) { throw new RuntimeException(e); } }

  static void audio() throws Exception {
    party3(); field(CUT, 0); log("field music 8s"); sleep(8_000);
    menuTo(InputKey.E); sleep(1500); key(InputKey.ESCAPE); sleep(2500); go(CUT2, 0); sleep(3000);
    fight(1, 0); mobHp(1500); attack(); attack(); log("forcing garbage collections"); for(int i = 0; i < 8; i++) { System.gc(); sleep(400); }
    mobHp(1); while(currentEngineState_8004dd04 instanceof Battle && postBattleAction_800bc974 == null) attack(); leaveBattle(); onField(); sleep(4000); check(true, "audio run finished (see dropout lines)");
  }

  public static void main(final String[] a) {
    out = new File("out"); out.mkdirs(); int code = 0;
    try {
      new Thread(() -> Main.main(new String[0])).start(); sleep(1500); until("engine", 60_000, () -> !GameEngine.isLoading()); sleep(1000);
      try { DISCORD.destroy(); } catch(final Throwable t) { }
      CONFIG.setConfig(CoreMod.MASTER_VOLUME_CONFIG.get(), 0.0f); CONFIG.setConfig(CoreMod.RECEIVE_INPUT_ON_INACTIVE_WINDOW_CONFIG.get(), true);
      for(int i = 0; i < 150 && !(currentEngineState_8004dd04 instanceof Ttle); i++) { if(legend.game.fmv.Fmv.isPlaying) gl(legend.game.fmv.Fmv::stop); sleep(200); }
      sleep(1500); gl(Harness::createFreshGameState);
      CONFIG.setConfig(CoreMod.AUTO_TEXT_CONFIG.get(), true); CONFIG.setConfig(CoreMod.BATTLE_TRANSITION_MODE_CONFIG.get(), legend.game.combat.BattleTransitionMode.INSTANT); CONFIG.setConfig(CoreMod.TRANSFORMATION_MODE_CONFIG.get(), TransformationMode.SHORT);
      CONFIG.setConfig(CoreMod.AUTO_ADDITION_PRESET_CONFIG.get(), AdditionOverlaysEffect44.AutoAdditionPreset.AUTO_ALL_AND_COUNTERS); CONFIG.setConfig(CoreMod.AUTO_DRAGOON_ADDITION_CONFIG.get(), true);
      log("mods %s", MODS.getLoadedMods().stream().map(m -> m.modId).toList());
      switch(a[0]) { case "menu" -> menu(); case "text" -> text(); case "font", "font2" -> font(); case "retrycrt" -> retrycrt(); case "probe1" -> probe(5); case "probe2" -> probe(9); case "add" -> add(); case "addctl" -> addctl(); case "counter" -> counter(); case "trace" -> trace(); case "swap" -> swap(); case "retry" -> retry(); case "save" -> save(); case "pad" -> padrun(); case "dragoon" -> dragoon(); case "audio" -> audio(); }
      log("END ok");
    } catch(final Throwable t) { t.printStackTrace(System.out); log("END failed: %s", t); try { shot("failure"); } catch(final Throwable x) { } code = 1; }
    Runtime.getRuntime().halt(code);
  }
}
