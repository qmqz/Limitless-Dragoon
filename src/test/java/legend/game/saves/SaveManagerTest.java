package legend.game.saves;

import legend.core.memory.types.IntRef;
import legend.game.inventory.screens.Control;
import legend.game.types.GameState52c;
import legend.game.unpacker.FileData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SaveManagerTest {
  @TempDir
  Path tempDir;

  private SaveManager newSaveManager() {
    return new SaveManager(this.tempDir.resolve("saves"), SaveVersion.V10, (name, data, offset, ct, es, gs) -> { });
  }

  private Campaign loadEmptyTestCampaign(final SaveManager manager, final Path campaignDir) {
    return Campaign.load(manager, campaignDir, new ConfigRegistry(), null);
  }

  private static byte[] buildMemcardWithSlot(final int slotIndex, final String regionCode) {
    final byte[] card = new byte[0x2_0000];
    card[0] = 'M';
    card[1] = 'C';
    final int entryOffset = slotIndex * 0x80;
    card[entryOffset] = 0x51;
    final byte[] regionBytes = regionCode.getBytes(StandardCharsets.US_ASCII);
    System.arraycopy(regionBytes, 0, card, entryOffset + 0x0a, Math.min(regionBytes.length, 0x10));
    return card;
  }

  private static SavedGame stubSave(final Campaign campaign, final String saveName) {
    return new SavedGame(campaign, "V10", "stub", saveName, null, new ConfigCollection(false)) {
      @Override
      public boolean isValid() {
        return true;
      }

      @Override
      public Control createSaveCard() {
        throw new UnsupportedOperationException();
      }

      @Override
      public GameState52c createGameState() {
        throw new UnsupportedOperationException();
      }
    };
  }

  @Test
  void writeFileAtomicallyCreatesParentDirsWritesBytesAndLeavesNoTempFile() throws IOException {
    final Path target = this.tempDir.resolve("nested/dir/save_slot.dsav");
    final byte[] payload = "atomic-save-v1".getBytes(StandardCharsets.UTF_8);

    SaveManager.writeFileAtomically(target, payload);

    assertArrayEquals(payload, Files.readAllBytes(target));
    try(final Stream<Path> files = Files.list(target.getParent())) {
      assertEquals(List.of(target), files.toList());
    }
  }

  @Test
  void writeFileAtomicallyOverwritesCleanlyWithoutTrailingBytes() throws IOException {
    final Path target = this.tempDir.resolve("slot.dsav");
    SaveManager.writeFileAtomically(target, "much-longer-initial-content-1234567890".getBytes(StandardCharsets.UTF_8));
    final byte[] replacement = "short-v2".getBytes(StandardCharsets.UTF_8);

    SaveManager.writeFileAtomically(target, replacement);

    assertArrayEquals(replacement, Files.readAllBytes(target));
    try(final Stream<Path> files = Files.list(this.tempDir)) {
      assertEquals(List.of(target), files.toList());
    }
  }

  @Test
  void writeFileAtomicallyPreservesOriginalAndDeletesTempFileOnWriteFailure() throws IOException {
    final Path target = this.tempDir.resolve("existing.dsav");
    final byte[] original = "known-good-save".getBytes(StandardCharsets.UTF_8);
    Files.write(target, original);

    assertThrows(IOException.class, () -> SaveManager.writeFileAtomically(target, out -> {
      out.write("partial-corrupt".getBytes(StandardCharsets.UTF_8));
      throw new IOException("Simulated disk failure");
    }));

    assertArrayEquals(original, Files.readAllBytes(target));
    try(final Stream<Path> files = Files.list(this.tempDir)) {
      assertEquals(List.of(target), files.toList());
    }
  }

  @Test
  void writeFileAtomicallySupportsShortFilenames() throws IOException {
    final Path target = this.tempDir.resolve("a");
    final byte[] payload = {1, 2, 3};

    SaveManager.writeFileAtomically(target, payload);

    assertArrayEquals(payload, Files.readAllBytes(target));
    try(final Stream<Path> files = Files.list(this.tempDir)) {
      assertEquals(List.of(target), files.toList());
    }
  }

  @Test
  void newSavePreservesCollidingSlotsAndExplicitOverwriteStillTargetsTheChosenFile() throws Exception {
    final SaveManager manager = new SaveManager(this.tempDir, SaveVersion.V10, (name, data, offset, ct, es, gs) -> data.writeString(offset, name));
    final GameState52c state = new GameState52c();
    state.campaign = this.loadEmptyTestCampaign(manager, this.tempDir);

    final Path first = manager.newSave("Field 1", null, null, state);
    final byte[] original = Files.readAllBytes(first);
    final Path second = manager.newSave("FIELD 1", null, null, state);
    assertFalse(Files.isSameFile(first, second));
    assertArrayEquals(original, Files.readAllBytes(first));
    assertEquals("FIELD 1", new FileData(Files.readAllBytes(second)).readString(new IntRef().set(4)));

    final String stem = second.getFileName().toString().replace(".dsav", "");
    assertEquals(second, manager.overwriteSave(stem, "Updated", null, null, state));
    assertEquals("Updated", new FileData(Files.readAllBytes(second)).readString(new IntRef().set(4)));
    assertArrayEquals(original, Files.readAllBytes(first));
  }

  @Test
  void loadDataRejectsTruncatedAndCorruptedSavesWithInvalidSaveException() {
    final SaveManager manager = this.newSaveManager();
    final byte[] truncatedV10 = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putInt(SaveVersion.V10.code).putShort((short)0x1234).array();

    assertThrows(InvalidSaveException.class, () -> manager.loadData(null, "null_data", null));
    assertThrows(InvalidSaveException.class, () -> manager.loadData(null, "empty", new FileData(new byte[0])));
    assertThrows(InvalidSaveException.class, () -> manager.loadData(null, "short1", new FileData(new byte[]{1})));
    assertThrows(InvalidSaveException.class, () -> manager.loadData(null, "short3", new FileData(new byte[]{1, 2, 3})));
    assertThrows(InvalidSaveException.class, () -> manager.loadData(null, "garbage", new FileData(new byte[]{0, 1, 2, 3, 4, 5, 6, 7})));
    assertThrows(InvalidSaveException.class, () -> manager.loadData(null, "truncated_v10", new FileData(truncatedV10)));
  }

  @Test
  void campaignHasSaveReturnsFalseWhenMissingEmptyOrOnlyCorruptSavesExist() throws IOException {
    final SaveManager manager = this.newSaveManager();

    final Campaign missing = this.loadEmptyTestCampaign(manager, this.tempDir.resolve("missing_campaign"));
    assertNull(missing.latestSave);
    assertFalse(missing.hasSave());

    final Path emptyDir = Files.createDirectories(this.tempDir.resolve("empty_campaign"));
    final Campaign empty = this.loadEmptyTestCampaign(manager, emptyDir);
    assertNull(empty.latestSave);
    assertFalse(empty.hasSave());

    final Path corruptDir = Files.createDirectories(this.tempDir.resolve("corrupt_campaign"));
    Files.write(corruptDir.resolve("zero.dsav"), new byte[0]);
    Files.write(corruptDir.resolve("bad_magic.dsav"), new byte[]{9, 8, 7, 6, 5});
    Files.write(corruptDir.resolve("upper.DSAV"), new byte[]{1, 2, 3, 4});
    final byte[] badV10 = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(SaveVersion.V10.code).putInt(0).array();
    Files.write(corruptDir.resolve("corrupt_v10.dsav"), badV10);

    final Campaign corrupt = this.loadEmptyTestCampaign(manager, corruptDir);
    assertNull(corrupt.latestSave);
    assertFalse(corrupt.hasSave());
  }

  @Test
  void deleteSaveRejectsPathTraversalAndUsesDeleteIfExists() throws IOException {
    final SaveManager manager = this.newSaveManager();
    final Path otherCampaignDir = Files.createDirectories(this.tempDir.resolve("other_campaign"));
    final Path victim = otherCampaignDir.resolve("victim.dsav");
    Files.write(victim, new byte[]{1, 2, 3});

    final Path campaignDir = Files.createDirectories(this.tempDir.resolve("my_campaign"));
    final Path ownSave = campaignDir.resolve("slot_1.dsav");
    Files.write(ownSave, new byte[]{4, 5, 6});

    final Campaign campaign = this.loadEmptyTestCampaign(manager, campaignDir);

    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave(null));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave(""));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("   "));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("../other_campaign/victim"));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("..\\other_campaign\\victim"));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("sub/slot_1"));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("/etc/passwd"));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("C:slot_1"));
    assertThrows(IllegalArgumentException.class, () -> campaign.deleteSave("slot_1\0evil"));

    assertTrue(Files.exists(victim));
    assertTrue(Files.exists(ownSave));

    campaign.deleteSave("slot_1");
    assertFalse(Files.exists(ownSave));

    // Deleting an already-absent valid save name must not throw
    campaign.deleteSave("slot_1");
    assertTrue(Files.exists(victim));
  }

  @Test
  void findMemcardsChecksSlots1Through15CaseInsensitively() throws IOException {
    final SaveManager manager = this.newSaveManager();
    final Path savesDir = Files.createDirectories(this.tempDir.resolve("saves"));

    final Path slot15 = savesDir.resolve("a_slot15.mcr");
    final Path pastHeader = savesDir.resolve("b_slot16_icon.mcr");
    final Path mixedCase = savesDir.resolve("c_mixed_case.mcr");

    Files.write(slot15, buildMemcardWithSlot(15, "BASCUS-94491drgn"));
    Files.write(pastHeader, buildMemcardWithSlot(16, "BASCUS-94491drgn"));
    Files.write(mixedCase, buildMemcardWithSlot(1, "bascus-94491DRGN"));

    final List<Path> found = manager.findMemcards();
    assertEquals(List.of(slot15, mixedCase), found);
  }

  @Test
  void generateSaveNameGuardsOverflowAndInvalidEntries() {
    final SaveManager manager = this.newSaveManager();
    final Campaign campaign = this.loadEmptyTestCampaign(manager, this.tempDir.resolve("naming_campaign"));

    final List<CompletableFuture<SavedGame>> existing = List.of(
      CompletableFuture.completedFuture(stubSave(campaign, "Indels 5")),
      CompletableFuture.completedFuture(stubSave(campaign, "Indels 2147483647")),
      CompletableFuture.completedFuture(stubSave(campaign, "Indels 99999999999999999999999999")),
      CompletableFuture.completedFuture(stubSave(campaign, "Indels abc")),
      CompletableFuture.completedFuture(stubSave(campaign, "Other 99")),
      CompletableFuture.completedFuture(null),
      CompletableFuture.failedFuture(new InvalidSaveException("broken"))
    );

    assertEquals("Indels 2147483648", manager.generateSaveName(existing, "Indels"));
  }
}
