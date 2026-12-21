package legend.game.combat;

import legend.core.Random;
import legend.core.gte.MV;
import legend.core.memory.types.IntRef;
import legend.core.tags.MapTag;
import legend.game.additions.AdditionHits80;
import legend.game.additions.UnlockState;
import legend.game.characters.CharacterAdditionInfo;
import legend.game.characters.CharacterData2c;
import legend.game.characters.CharacterSpellInfo;
import legend.game.characters.CharacterTemplate;
import legend.game.characters.Element;
import legend.game.characters.LevelUpActions;
import legend.game.characters.StatCollection;
import legend.game.combat.bent.PlayerBattleEntity;
import legend.game.combat.encounters.Encounter;
import legend.game.combat.types.BattleAsset08;
import legend.game.combat.types.BattleStateEf4;
import legend.game.inventory.CanEquip;
import legend.game.inventory.Equipment;
import legend.game.saves.SavedCharacter;
import legend.game.textures.Image;
import legend.game.types.EquipmentSlot;
import legend.game.types.GameState52c;
import legend.game.types.Model124;
import legend.game.unpacker.FileData;
import legend.turnorder.TurnOrderMod;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave4CombatTest {
  @Test
  void turnOrderModCapsIterationsAndUsesMinimumSpeedForZeroOrNegativeSpeeds() {
    final int[] turnValues = {0, 0};
    final int[] speeds = {0, -15};
    final Random rng = new Random();
    rng.setSeed(12345L);
    final List<Integer> order = new ArrayList<>();

    final int iterations = TurnOrderMod.simulateTurnValues(
      turnValues,
      speeds,
      rng,
      TurnOrderMod.MAX_PREVIEW_TURNS,
      TurnOrderMod.MAX_TURN_ITERATIONS,
      order
    );

    assertEquals(TurnOrderMod.MAX_TURN_ITERATIONS, iterations);
    assertTrue(turnValues[0] >= TurnOrderMod.MAX_TURN_ITERATIONS);
    assertTrue(turnValues[1] >= TurnOrderMod.MAX_TURN_ITERATIONS);
    assertTrue(order.isEmpty());
  }

  @Test
  void turnOrderModNormalSpeedsPredictDeterministicallyAndEmptyExitsImmediately() {
    final List<Integer> emptyOrder = new ArrayList<>();
    assertEquals(0, TurnOrderMod.simulateTurnValues(new int[0], new int[0], new Random(), 6, 192, emptyOrder));
    assertTrue(emptyOrder.isEmpty());

    final int[] tv1 = {10, 20, 30};
    final int[] tv2 = {10, 20, 30};
    final int[] speeds = {50, 30, 80};
    final Random rng1 = new Random();
    final Random rng2 = new Random();
    rng1.setSeed(987654321L);
    rng2.setSeed(987654321L);
    final List<Integer> order1 = new ArrayList<>();
    final List<Integer> order2 = new ArrayList<>();

    final int it1 = TurnOrderMod.simulateTurnValues(tv1, speeds, rng1, TurnOrderMod.MAX_PREVIEW_TURNS, TurnOrderMod.MAX_TURN_ITERATIONS, order1);
    final int it2 = TurnOrderMod.simulateTurnValues(tv2, speeds, rng2, TurnOrderMod.MAX_PREVIEW_TURNS, TurnOrderMod.MAX_TURN_ITERATIONS, order2);

    assertEquals(TurnOrderMod.MAX_PREVIEW_TURNS, order1.size());
    assertTrue(it1 < TurnOrderMod.MAX_TURN_ITERATIONS);
    assertEquals(it1, it2);
    assertEquals(order1, order2);
    assertArrayEquals(tv1, tv2);

    assertEquals(19, TurnOrderMod.computeBoxHeight(0));
    assertEquals(27, TurnOrderMod.computeBoxHeight(1));
    assertEquals(67, TurnOrderMod.computeBoxHeight(6));
    assertEquals(19, TurnOrderMod.computeBoxHeight(-3));
  }

  @Test
  void encounterMasksUniqueIdsTo9BitsAndIsolatesCameraIndices() {
    final Encounter encounter = new Encounter(
      242, 100, 10, 20,
      1, 2, 3, 4,
      0xffff, 0xff,
      new Encounter.Monster(267, new Vector3f()),
      new Encounter.Monster(267 | 0x200, new Vector3f()),
      new Encounter.Monster(268 | 0x400, new Vector3f()),
      new Encounter.Monster(269 | 0x800, new Vector3f())
    );

    assertEquals(3, encounter.uniqueIds.size());
    assertTrue(encounter.uniqueIds.contains(267));
    assertTrue(encounter.uniqueIds.contains(268));
    assertTrue(encounter.uniqueIds.contains(269));
    assertFalse(encounter.uniqueIds.contains(267 | 0x200));

    final int[] copy = encounter.copyCameraPosIndices();
    assertArrayEquals(new int[] {1, 2, 3, 4}, copy);
    assertNotSame(encounter.cameraPosIndices, copy);
    copy[0] = 99;
    assertEquals(1, encounter.get(6));
    assertEquals(1, encounter.cameraPosIndices[0]);

    encounter.set(6, 55);
    encounter.set(9, 77);
    assertEquals(55, encounter.get(6));
    assertEquals(55, encounter.getCameraPosIndex(0));
    assertEquals(77, encounter.get(9));
    assertEquals(77, encounter.getCameraPosIndex(3));
    assertArrayEquals(new int[] {1, 2, 3, 4}, encounter.cameraPosIndices);
    assertArrayEquals(new int[] {1, 2, 3, 4}, encounter.copyCameraPosIndices());

    encounter.resetCameraPosIndices();
    assertEquals(1, encounter.get(6));
    assertEquals(4, encounter.get(9));
  }

  @Test
  void characterData2cSetCopiesHasTransformedAndDeepCopiesCollections() {
    final CharacterTemplate template = new DummyCharacterTemplate();
    final CharacterData2c source = new CharacterData2c(null, template, new StatCollection());
    final CharacterData2c target = new CharacterData2c(null, template, new StatCollection());

    final RegistryId additionId = new RegistryId("test", "double_slash");
    final RegistryId spellId = new RegistryId("test", "flameshot");
    final CharacterAdditionInfo addInfo = new CharacterAdditionInfo(List.of());
    addInfo.level = 5;
    addInfo.xp = 80;
    addInfo.setUnlockState(UnlockState.UNLOCKED, 42);
    source.addAddition(additionId, addInfo);
    source.addSpell(spellId, new CharacterSpellInfo(List.of(), UnlockState.UNLOCKED, 12));

    source.xp_00 = 1234;
    source.partyFlags_04 = CharacterData2c.IN_PARTY | CharacterData2c.CAN_BE_IN_PARTY;
    source.dlevelXp_0e = 99;
    source.status_10 = 0x80;
    source.level_12 = 15;
    source.dlevel_13 = 3;
    source.selectedAddition_19 = additionId;
    source.hasTransformed = true;

    target.set(source);

    assertTrue(target.hasTransformed);
    assertEquals(1234, target.xp_00);
    assertEquals(source.partyFlags_04, target.partyFlags_04);
    assertEquals(99, target.dlevelXp_0e);
    assertEquals(0x80, target.status_10);
    assertEquals(15, target.level_12);
    assertEquals(3, target.dlevel_13);
    assertEquals(additionId, target.selectedAddition_19);
    assertEquals(5, target.getAdditionInfo(additionId).level);
    assertEquals(UnlockState.UNLOCKED, target.getSpellInfo(spellId).getUnlockState());

    // Mutate source after copy to verify independence
    source.getAdditionInfo(additionId).level = 1;
    source.getSpellInfo(spellId).setUnlockState(UnlockState.LOCKED, -1);
    source.hasTransformed = false;

    assertTrue(target.hasTransformed);
    assertEquals(5, target.getAdditionInfo(additionId).level);
    assertEquals(UnlockState.UNLOCKED, target.getSpellInfo(spellId).getUnlockState());

    target.set(source);
    assertFalse(target.hasTransformed);
  }

  @Test
  void model124SetCopiesInterpolationFieldsAndPs1Depth() {
    final Model124 source = new Model124("src");
    final Model124 target = new Model124("dst");

    source.remainingFrames_9e = 12;
    source.subFrameIndex = 7;
    source.disableInterpolation_a2 = true;
    source.interpolationScale = 2.5f;
    source.usePs1Depth = true;
    source.shadowSize_10c.set(1.5f, 2.0f, 3.0f);
    source.shadowOffset_118.set(4.0f, 5.0f, 6.0f);

    target.set(source);

    assertEquals(12, target.remainingFrames_9e);
    assertEquals(7, target.subFrameIndex);
    assertTrue(target.disableInterpolation_a2);
    assertEquals(2.5f, target.interpolationScale);
    assertTrue(target.usePs1Depth);
    assertEquals(source.shadowSize_10c, target.shadowSize_10c);
    assertEquals(source.shadowOffset_118, target.shadowOffset_118);
    assertNotSame(source.shadowSize_10c, target.shadowSize_10c);
    assertNotSame(source.shadowOffset_118, target.shadowOffset_118);
  }

  @Test
  void battleStateEf4ClearsInFlightAssetsCancelsTokenAndHandlesEmptyTurnList() {
    final BattleStateEf4 state = new BattleStateEf4();
    final int inFlightIndex = state.getFreeGlobalAssetIndex();
    final BattleAsset08 inFlight = state.getGlobalAsset(inFlightIndex);
    inFlight.data_00 = new FileData(new byte[] {1, 2, 3});
    assertEquals(1, inFlight.state_04);

    final AtomicBoolean oldToken = state.getAssetLoadToken();
    assertFalse(oldToken.get());

    state.deallocateLoadedGlobalAssets();

    assertTrue(oldToken.get());
    assertFalse(state.getAssetLoadToken().get());
    assertNotSame(oldToken, state.getAssetLoadToken());
    assertEquals(0, inFlight.state_04);
    assertNull(inFlight.data_00);

    // Late callback after teardown must not repopulate the cleared slot
    state.globalAssetLoaded(new FileData(new byte[] {9, 9}), inFlightIndex);
    assertEquals(0, inFlight.state_04);
    assertNull(inFlight.data_00);

    // Empty alive entity list must not throw NoSuchElementException
    assertNull(state.getCurrentTurnBent());
  }

  private static final class DummyCharacterTemplate extends CharacterTemplate {
    @Override
    public String getTranslationKey() {
      return "test.dummy";
    }

    @Override
    protected CharacterData2c makeCharacter(final GameState52c gameState) {
      throw new UnsupportedOperationException();
    }

    @Override
    public SavedCharacter deserialize(final FileData data, final IntRef offset) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void serialize(final CharacterData2c character, final MapTag tag) {
      throw new UnsupportedOperationException();
    }

    @Override
    public SavedCharacter deserialize(final MapTag tag) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Image loadPortrait() {
      throw new UnsupportedOperationException();
    }

    @Override
    public void renderTransformIcon(final CharacterData2c character, final PlayerBattleEntity bent, final MV transforms, final int frame) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void applyLevelUp(final CharacterData2c character, final LevelUpActions actions) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void applyDragoonLevelUp(final CharacterData2c character, final LevelUpActions actions) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void checkUnlocks(final CharacterData2c character, final LevelUpActions actions) {
      throw new UnsupportedOperationException();
    }

    @Override
    public int getXpToNextLevel(final CharacterData2c character) {
      return 0;
    }

    @Override
    public int getDxpToNextLevel(final CharacterData2c character) {
      return 0;
    }

    @Override
    public Element getElement(final CharacterData2c character) {
      return null;
    }

    @Override
    public boolean hasDragoon(final CharacterData2c character) {
      return false;
    }

    @Override
    public AdditionHits80 getDragoonAddition(final CharacterData2c character) {
      return null;
    }

    @Override
    public CanEquip canEquip(final CharacterData2c character, final EquipmentSlot slot, final Equipment equipment) {
      return CanEquip.DENY;
    }

    @Override
    public Path getAttackSoundsPath(final CharacterData2c character, final PlayerBattleEntity bent) {
      return null;
    }

    @Override
    public Path getDragoonAttackSoundsPath(final CharacterData2c character, final PlayerBattleEntity bent) {
      return null;
    }

    @Override
    public Path getDragoonTransformSoundsPath(final CharacterData2c character, final PlayerBattleEntity bent) {
      return null;
    }

    @Override
    public Path getBattleModelPath(final CharacterData2c character, final PlayerBattleEntity bent) {
      return null;
    }

    @Override
    public Path getBattleTexturePath(final CharacterData2c character, final PlayerBattleEntity bent) {
      return null;
    }

    @Override
    public Path getBattleSoundsPath(final CharacterData2c character, final PlayerBattleEntity bent) {
      return null;
    }

    @Override
    public void loadWorldMapModel(final CharacterData2c character, final Consumer<List<FileData>> onLoad) {
      throw new UnsupportedOperationException();
    }

    @Override
    public CompletableFuture<List<FileData>> loadAttackAnimations(final CharacterData2c character, final PlayerBattleEntity bent) {
      throw new UnsupportedOperationException();
    }

    @Override
    public int getWeaponTrailColour(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getSpellRingColour(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getParticleColour(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getLeftHandModelPart(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getRightHandModelPart(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getFootModelPart(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getWeaponModelPart(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getWeaponTrailVertexComponent(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getShadowSize(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getSpecialTransformStage(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getDragoonTransformDeff(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getDragoonAttackDeff(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int getDragoonAttackSounds(final CharacterData2c character, final PlayerBattleEntity bent) {
      return 0;
    }

    @Override
    public int[] getSpBarColours(final int index) {
      return new int[0];
    }
  }
}
