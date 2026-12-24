package legend.turnorder;

import legend.core.Random;
import legend.game.combat.Battle;
import legend.game.combat.bent.BattleEntity27c;
import legend.game.combat.bent.MonsterBattleEntity;
import legend.game.combat.bent.PlayerBattleEntity;
import legend.game.combat.ui.BattleMenuStruct58;
import legend.game.i18n.I18n;
import legend.game.inventory.ItemIcon;
import legend.game.inventory.screens.FontOptions;
import legend.game.inventory.screens.TextColour;
import legend.game.modding.events.RenderEvent;
import legend.game.modding.events.battle.BattleEndedEvent;
import legend.game.modding.events.battle.BattleEntityTurnEvent;
import legend.game.modding.events.gamestate.GameLoadedEvent;
import legend.game.saves.ConfigRegistryEvent;
import legend.game.scripting.ScriptState;
import legend.game.types.Renderable58;
import legend.game.ui.UiBox;
import legend.lodmod.LodMod;
import org.legendofdragoon.modloader.Mod;
import org.legendofdragoon.modloader.events.EventListener;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.DEFAULT_FONT;
import static legend.core.GameEngine.EVENTS;
import static legend.core.GameEngine.RENDERER;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Menus.uploadRenderable;
import static legend.game.SItem.renderCharacterPortrait;
import static legend.game.Scus94491BpeSegment_8006.battleState_8006e398;
import static legend.game.Text.renderText;
import static legend.game.Text.textZ_800bdf00;
import static legend.game.combat.bent.BattleEntity27c.FLAG_400;
import static legend.game.combat.bent.BattleEntity27c.FLAG_CURRENT_TURN;
import static legend.turnorder.TurnOrderConfigs.SHOW_TURN_ORDER;

@Mod(id = TurnOrderMod.MOD_ID, version = "^3.0.0")
public class TurnOrderMod {
  public static final String MOD_ID = "turn_order";

  public static RegistryId id(final String entryId) {
    return new RegistryId(MOD_ID, entryId);
  }

  private static final FontOptions FONT = new FontOptions().size(0.45f);
  public static final int MAX_PREVIEW_TURNS = 6;
  public static final int MAX_TURN_ITERATIONS = 32 * MAX_PREVIEW_TURNS;
  public static final int TURN_THRESHOLD = 0xd9;
  private static final int BOX_BASE_HEIGHT = 14;
  private static final int BOX_ROW_HEIGHT = 8;
  private static final int BOX_BOTTOM_PADDING = 5;

  private UiBox background;
  private boolean visible;

  private final Random random = new Random();

  private final List<TurnOrder> sortedBents = new ArrayList<>();
  private final List<TurnOrder> turns = new ArrayList<>();

  public TurnOrderMod() {
    EVENTS.register(this);
  }

  public boolean isVisible() {
    return this.visible;
  }

  public float getCurrentWidth() {
    return this.background != null ? this.background.getWidth() : 0.0f;
  }

  public float getCurrentHeight() {
    return this.background != null ? this.background.getHeight() : 0.0f;
  }

  @EventListener
  public void onRegisterConfig(final ConfigRegistryEvent event) {
    TurnOrderConfigs.register(event);
  }

  @EventListener
  public void onGameLoaded(final GameLoadedEvent event) {
    this.background = new UiBox();
    if(RENDERER != null) {
      RENDERER.setCrtExclusionBoundsProvider(this::getCrtExclusionBounds);
    }
  }

  private boolean getCrtExclusionBounds(final float[] outBounds) {
    if(this.visible && this.background != null && currentEngineState_8004dd04 instanceof final Battle battle && !battle.isBattleDisabled() && SHOW_TURN_ORDER.isValid() && CONFIG.getConfig(SHOW_TURN_ORDER.get())) {
      final float boxWidth = this.background.getWidth();
      final float boxHeight = this.background.getHeight();
      if(boxWidth <= 0.0f || boxHeight <= 0.0f) {
        return false;
      }

      final float xOffset = RENDERER.getWidescreenOrthoOffsetX();
      final float orthoWidth = RENDERER.getNativeWidth() + xOffset * 2.0f;
      final float orthoHeight = RENDERER.getNativeHeight();
      if(orthoWidth <= 0.0f || orthoHeight <= 0.0f) {
        return false;
      }

      final float boxLeft = 3.5f;
      final float boxTop = 4.0f;
      outBounds[0] = boxLeft / orthoWidth;
      outBounds[1] = (orthoHeight - boxTop - boxHeight) / orthoHeight;
      outBounds[2] = (boxLeft + boxWidth) / orthoWidth;
      outBounds[3] = (orthoHeight - boxTop) / orthoHeight;
      return true;
    }
    return false;
  }

  @EventListener
  public void battleEndedEvent(final BattleEndedEvent event) {
    this.visible = false;
  }

  @EventListener
  public void onTurnStarted(final BattleEntityTurnEvent<?> event) {
    if(battleState_8006e398 == null) {
      return;
    }

    this.visible = true;

    this.sortedBents.clear();
    this.turns.clear();

    final int aliveCount = Math.min(battleState_8006e398.getAliveBentCount(), battleState_8006e398.aliveBents_e78.size());
    for(int bentIndex = 0; bentIndex < aliveCount; bentIndex++) {
      final ScriptState<? extends BattleEntity27c> state = battleState_8006e398.aliveBents_e78.get(bentIndex);
      if(state != null && state.innerStruct_00 != null) {
        this.turns.add(new TurnOrder(state.innerStruct_00));
      }
    }

    this.random.setSeed(battleState_8006e398.getTurnOrderSeed());
    simulateTurnOrder(
      this.turns,
      this.sortedBents,
      turn -> turn.bent.stats.getStat(LodMod.SPEED_STAT.get()).get(),
      this.random,
      MAX_PREVIEW_TURNS,
      MAX_TURN_ITERATIONS
    );

    int prefixCount = 0;
    for(int bentIndex = 0; bentIndex < aliveCount; bentIndex++) {
      final ScriptState<? extends BattleEntity27c> state = battleState_8006e398.aliveBents_e78.get(bentIndex);

      if(state != null && state.innerStruct_00 != null && state.hasAnyFlag(FLAG_400 | FLAG_CURRENT_TURN)) {
        if(addFirstUnique(this.sortedBents, new TurnOrder(state.innerStruct_00), prefixCount)) {
          prefixCount++;
        }
      }
    }

    final ScriptState<? extends BattleEntity27c> forcedTurn = battleState_8006e398.getForcedTurnBent();
    if(forcedTurn != null && forcedTurn.innerStruct_00 != null) {
      addFirstUnique(this.sortedBents, TurnOrder.interrupt(forcedTurn.innerStruct_00), prefixCount);
    }

    final float x = 5.5f;
    float longestName = 0.0f;
    for(int bentIndex = 0; bentIndex < this.sortedBents.size(); bentIndex++) {
      final TurnOrder turn = this.sortedBents.get(bentIndex);
      final float textWidth = DEFAULT_FONT.textWidth(turn.bent.getName()) * FONT.getSize();
      longestName = Math.max(textWidth, longestName);
    }

    if(this.background != null) {
      final float boxWidth = Math.max(longestName + x + 15.0f, 50.0f);
      this.background.setSize(Math.round(boxWidth), computeBoxHeight(this.sortedBents.size()));
    }
  }

  public static int simulateTurnOrder(
    final List<TurnOrder> turns,
    final List<TurnOrder> sortedBents,
    final ToIntFunction<TurnOrder> speedGetter,
    final Random rng,
    final int maxTurns,
    final int maxIterations
  ) {
    sortedBents.clear();
    if(turns.isEmpty()) {
      return 0;
    }

    final int[] turnValues = new int[turns.size()];
    final int[] speeds = new int[turns.size()];
    for(int i = 0; i < turns.size(); i++) {
      final TurnOrder turn = turns.get(i);
      turnValues[i] = turn.turnValue;
      speeds[i] = speedGetter.applyAsInt(turn);
    }

    final List<Integer> orderIndices = new ArrayList<>(Math.max(0, maxTurns));
    final int iterations = simulateTurnValues(turnValues, speeds, rng, maxTurns, maxIterations, orderIndices);

    for(int i = 0; i < turns.size(); i++) {
      turns.get(i).turnValue = turnValues[i];
    }

    for(final int idx : orderIndices) {
      sortedBents.add(turns.get(idx));
    }

    return iterations;
  }

  public static int simulateTurnValues(
    final int[] turnValues,
    final int[] speeds,
    final Random rng,
    final int maxTurns,
    final int maxIterations,
    final List<Integer> outTurnIndices
  ) {
    outTurnIndices.clear();
    final int count = Math.min(turnValues.length, speeds.length);
    if(count == 0) {
      return 0;
    }

    int processedBents = 0;
    int iterations = 0;

    while(processedBents < maxTurns && iterations < maxIterations) {
      iterations++;
      int highestTurnValue = 0;
      int highestIndex = 0;
      for(int i = 0; i < count; i++) {
        final int turnValue = turnValues[i];

        if(highestTurnValue <= turnValue) {
          highestTurnValue = turnValue;
          highestIndex = i;
        }
      }

      if(highestTurnValue > TURN_THRESHOLD) {
        turnValues[highestIndex] -= TURN_THRESHOLD;
        outTurnIndices.add(highestIndex);
        processedBents++;
        // Match BattleStateEf4.getCurrentTurnBent()'s per-turn seed advance so preview tracks future turns accurately
        rng.setSeed(rng.nextLong());
      } else {
        for(int i = 0; i < count; i++) {
          final int effectiveSpeed = Math.max(1, speeds[i]);
          turnValues[i] += Math.round(effectiveSpeed * (rng.nextFloat() * 0.2f + 0.9f));
        }
      }
    }

    return iterations;
  }

  public static boolean addFirstUnique(final List<TurnOrder> sortedBents, final TurnOrder entry, final int prefixLength) {
    final int limit = Math.min(prefixLength, sortedBents.size());
    for(int i = 0; i < limit; i++) {
      if(sortedBents.get(i).bent == entry.bent) {
        if(entry.interrupt) {
          sortedBents.set(i, entry);
        }
        return false;
      }
    }

    sortedBents.addFirst(entry);
    return true;
  }

  public static int computeBoxHeight(final int entryCount) {
    return BOX_BASE_HEIGHT + Math.max(0, entryCount) * BOX_ROW_HEIGHT + BOX_BOTTOM_PADDING;
  }

  @EventListener
  public void onRender(final RenderEvent event) {
    if(this.visible && this.background != null && currentEngineState_8004dd04 instanceof final Battle battle && !battle.isBattleDisabled() && CONFIG.getConfig(SHOW_TURN_ORDER.get())) {
      final float xOffset = RENDERER.getWidescreenOrthoOffsetX();
      final float x = 5.5f;

      final int oldZ = textZ_800bdf00;
      textZ_800bdf00 = 40;
      this.background.setZ((textZ_800bdf00 * 4) + 1);

      for(int bentIndex = 0; bentIndex < this.sortedBents.size(); bentIndex++) {
        final TurnOrder turn = this.sortedBents.get(bentIndex);

        final boolean targeted = isTargeted(battle, turn);

        if(turn.interrupt) {
          FONT.colour(TextColour.RED);
        } else if(targeted) {
          FONT.colour(TextColour.YELLOW);
        } else if(bentIndex == 0) {
          FONT.colour(TextColour.WHITE);
        } else {
          FONT.colour(TextColour.LIGHT_GREY);
        }

        final float y = 14.0f + bentIndex * 8.0f;
        renderText(DEFAULT_FONT, turn.bent.getName(), x + 9.5f - xOffset, y, FONT);

        final int xIconPos = (int)(x - xOffset) + 5;
        final int yIconPos = (int)y - 6;
        this.renderTurnIcon(turn, xIconPos, yIconPos);
      }

      this.background.setPos(Math.round(x - 2 - xOffset), 4);
      this.background.render();
      FONT.colour(TextColour.YELLOW);
      renderText(I18n.translate("turn_order.title"), x + 1 - xOffset, 6, FONT);

      textZ_800bdf00 = oldZ;
    }
  }

  private static boolean isTargeted(final Battle battle, final TurnOrder turn) {
    if(battleState_8006e398 == null || battle.hud == null || battle.hud.battleMenu_800c6c34 == null) {
      return false;
    }

    final BattleMenuStruct58 menu = battle.hud.battleMenu_800c6c34;
    boolean targeted = false;

    if(menu.displayTargetArrowAndName_4c) {
      if(menu.combatantIndex_54 == -1) { // target all
        targeted = menu.targetType_50 == 2
          || (menu.targetType_50 == 0 && turn.bent instanceof PlayerBattleEntity)
          || (menu.targetType_50 == 1 && turn.bent instanceof MonsterBattleEntity);
      } else if(menu.targetType_50 == 0) { // player
        if(menu.combatantIndex_54 >= 0 && menu.combatantIndex_54 < battleState_8006e398.playerBents_e40.size()) {
          final ScriptState<PlayerBattleEntity> target = battleState_8006e398.playerBents_e40.get(menu.combatantIndex_54);
          targeted = target != null && turn.bent == target.innerStruct_00;
        }
      } else if(menu.targetType_50 == 1) { // monster
        if(menu.combatantIndex_54 >= 0 && menu.combatantIndex_54 < battleState_8006e398.aliveMonsterBents_ebc.size()) {
          final ScriptState<MonsterBattleEntity> target = battleState_8006e398.aliveMonsterBents_ebc.get(menu.combatantIndex_54);
          targeted = target != null && turn.bent == target.innerStruct_00;
        }
      } else if(menu.targetType_50 == 2) { // all / single alive bent
        if(menu.combatantIndex_54 >= 0 && menu.combatantIndex_54 < battleState_8006e398.aliveBents_e78.size()) {
          final ScriptState<? extends BattleEntity27c> target = battleState_8006e398.aliveBents_e78.get(menu.combatantIndex_54);
          targeted = target != null && turn.bent == target.innerStruct_00;
        }
      }
    }
    return targeted;
  }

  private void renderTurnIcon(final TurnOrder turn, final int xPos, final int yPos) {
    final float zIndex = textZ_800bdf00;
    if(turn.bent instanceof final PlayerBattleEntity player) {
      renderCharacterPortrait(player.charId_272, xPos - 3.5f, yPos + 4.5f, zIndex * 4.0f, 7.0f, 7.0f);
    } else {
      final Renderable58 skull = ItemIcon.SKULL.renderManual(xPos, yPos, 0);
      skull.z_3c = zIndex;
      skull.widthScale = 0.45f;
      skull.heightScale_38 = 0.45f;
      uploadRenderable(skull, 0, 0);
    }
  }
}
