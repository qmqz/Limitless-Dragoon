package legend.game;

import legend.core.GameEngine;
import legend.core.platform.input.ButtonInputActivation;
import legend.core.platform.input.InputActivation;
import legend.core.platform.input.InputButton;
import legend.core.platform.input.InputKey;
import legend.core.platform.input.ScancodeInputActivation;
import legend.game.inventory.WhichMenu;
import legend.game.inventory.screens.MainMenuScreen;
import legend.game.inventory.screens.MenuScreen;
import legend.game.inventory.screens.MenuStack;
import legend.game.inventory.screens.StandaloneOptionsCategoryScreen;
import legend.game.modding.coremod.CoreMod;
import legend.game.submap.SMap;
import legend.game.title.Ttle;
import legend.game.wmap.WMap;
import legend.lodmod.LodEngineStateTypes;
import legend.lodmod.LodMod;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.RENDERER;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.Menus.whichMenu_800bdc38;
import static legend.game.SItem.menuStack;
import static legend.game.Scus94491BpeSegment_8005.collidedPrimitiveIndex_80052c38;
import static legend.game.Scus94491BpeSegment_8005.submapCut_80052c30;
import static legend.game.Scus94491BpeSegment_8005.submapScene_80052c34;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/** E2E: Esc and Select open the options from the field and world map, and closing them doesn't immediately reopen them */
@TestMethodOrder(MethodOrderer.MethodName.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OptionsShortcutTest {
  @BeforeAll
  void bootEngine() {
    Assumptions.assumeTrue(
      Boolean.getBoolean("limitlessdragoon.e2e") && Files.isDirectory(Path.of("files", "SECT", "DRGN0.BIN")),
      "Skipped: E2E harness requires -Dlimitlessdragoon.e2e=true and unpacked game files in files/SECT/DRGN0.BIN."
    );

    Bootstrapper.loadEngine();
    GameEngine.DISCORD.destroy();
    CONFIG.setConfig(CoreMod.MASTER_VOLUME_CONFIG.get(), 0.0f);
    CONFIG.setConfig(CoreMod.RECEIVE_INPUT_ON_INACTIVE_WINDOW_CONFIG.get(), true);

    legend.core.DebugHelper.sleep(1000);
    Input.sendKeyPress(InputKey.RETURN);
    Wait.waitForFmvToStart();
    Input.sendKeyPress(InputKey.RETURN);
    Input.sendKeyPress(InputKey.RETURN);
    Wait.waitForFmvToStop();
    Wait.waitForEngineState(Ttle.class);
    // Registries create textures, so this has to run on the render thread
    final CompletableFuture<Void> ready = new CompletableFuture<>();
    RENDERER.addTask(() -> {
      try {
        Harness.createFreshGameState();
        ready.complete(null);
      } catch(final Throwable t) {
        ready.completeExceptionally(t);
      }
    });
    ready.join();
  }

  /** Bindings saved before Select was a default gain it, unless the player already uses Select or has saved since */
  @Test
  void test0_savedControls() {
    final var entry = CoreMod.CONTROLLER_KEYBINDS_CONFIG.get();
    final InputActivation esc = new ScancodeInputActivation(InputKey.ESCAPE);
    final InputActivation select = new ButtonInputActivation(InputButton.SELECT);

    final byte[] escOnly = entry.serializer.apply(Map.of(LodMod.INPUT_ACTION_GENERAL_OPEN_OPTIONS, List.of(esc)));
    assertEquals(2, savedOptions(Arrays.copyOf(escOnly, escOnly.length - 1)).size());
    assertEquals(1, savedOptions(escOnly).size());

    final byte[] selectInUse = entry.serializer.apply(Map.of(LodMod.INPUT_ACTION_GENERAL_OPEN_OPTIONS, List.of(esc), LodMod.INPUT_ACTION_GENERAL_RUN, List.of(select)));
    assertEquals(1, savedOptions(Arrays.copyOf(selectInUse, selectInUse.length - 1)).size());

    final byte[] selectInBattle = entry.serializer.apply(Map.of(LodMod.INPUT_ACTION_GENERAL_OPEN_OPTIONS, List.of(esc), LodMod.INPUT_ACTION_BTTL_CHARACTERS, List.of(select)));
    assertEquals(2, savedOptions(Arrays.copyOf(selectInBattle, selectInBattle.length - 1)).size());
  }

  private static List<InputActivation> savedOptions(final byte[] data) {
    return CoreMod.CONTROLLER_KEYBINDS_CONFIG.get().deserializer.apply(data).entrySet().stream()
      .filter(e -> e.getKey().getId().equals(LodMod.INPUT_ACTION_GENERAL_OPEN_OPTIONS.getId()))
      .findFirst().orElseThrow().getValue();
  }

  @Test
  @Timeout(60)
  void test1_field() {
    submapCut_80052c30 = 10;
    submapScene_80052c34 = 9;
    collidedPrimitiveIndex_80052c38 = 9;
    Harness.transitionToEngineState(LodEngineStateTypes.SUBMAP.get());
    Wait.waitForEngineState(SMap.class);
    this.checkShortcut();
  }

  @Test
  @Timeout(60)
  void test2_worldMap() {
    submapCut_80052c30 = 7;
    submapScene_80052c34 = 12;
    Harness.transitionToEngineState(LodEngineStateTypes.WORLD_MAP.get());
    Wait.waitForEngineState(WMap.class);
    this.checkShortcut();
  }

  private void checkShortcut() {
    this.checkShortcut("Esc", () -> Input.sendKeyPress(InputKey.ESCAPE), () -> Input.sendKeyPress(InputKey.RETURN), () -> Input.sendKeyPress(InputKey.ESCAPE), () -> Input.sendKeyPress(InputKey.E));
    this.checkShortcut("Select", () -> Input.sendButtonPress(InputButton.SELECT), () -> Input.sendButtonPress(InputButton.A), () -> Input.sendButtonPress(InputButton.B), () -> Input.sendButtonPress(InputButton.Y));
  }

  private void checkShortcut(final String name, final Runnable options, final Runnable confirm, final Runnable back, final Runnable inventory) {
    this.openMenu(name, options);
    assertInstanceOf(StandaloneOptionsCategoryScreen.class, this.topScreen());

    // Back goes from a page to the category list, not all the way out
    confirm.run();
    Wait.waitFor(() -> !(this.topScreen() instanceof StandaloneOptionsCategoryScreen), 5_000, "options page to open");
    back.run();
    Wait.waitFor(() -> this.topScreen() instanceof StandaloneOptionsCategoryScreen, 5_000, "return to category list");

    this.closeMenu(back);

    // The main menu still opens with its own key, and closing it doesn't open the options
    this.openMenu("Main menu", inventory);
    assertInstanceOf(MainMenuScreen.class, this.topScreen());
    this.closeMenu(back);
  }

  private void openMenu(final String name, final Runnable press) {
    final long start = System.currentTimeMillis();
    while(whichMenu_800bdc38 == WhichMenu.NONE_0) {
      if(System.currentTimeMillis() - start > 25_000) {
        throw new AssertionError(name + " did not open a menu");
      }

      press.run();
      legend.core.DebugHelper.sleep(1500);
    }

    this.waitForFadeIn();
  }

  private void closeMenu(final Runnable back) {
    back.run();
    Wait.waitFor(() -> whichMenu_800bdc38 == WhichMenu.NONE_0, 5_000, "menu to close");
    legend.core.DebugHelper.sleep(2500);
    assertEquals(WhichMenu.NONE_0, whichMenu_800bdc38, "Menu should stay closed");
    this.waitForFadeIn();
  }

  private void waitForFadeIn() {
    Wait.waitFor(() -> fullScreenEffect_800bb140.currentColour_28 == 0, 5_000, "fade in");
    legend.core.DebugHelper.sleep(250);
  }

  private MenuScreen topScreen() {
    try {
      final var field = MenuStack.class.getDeclaredField("screens");
      field.setAccessible(true);
      return (MenuScreen)((Deque<?>)field.get(menuStack)).peek();
    } catch(final ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }
}
