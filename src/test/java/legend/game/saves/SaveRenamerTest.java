package legend.game.saves;

import legend.core.IoHelper;
import legend.core.memory.types.IntRef;
import legend.core.tags.IntTag;
import legend.core.tags.ListTag;
import legend.core.tags.MapTag;
import legend.core.tags.StringTag;
import legend.game.inventory.screens.SaveGameScreen;
import legend.game.unpacker.ExpandableFileData;
import legend.game.unpacker.FileData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SaveRenamerTest {
  private static final FileTime OLD_TIME = FileTime.fromMillis(1_500_000_000_000L);

  @TempDir
  Path dir;

  private static byte[] v10(final String name) {
    final MapTag tag = new MapTag();
    tag.set("saveName", new StringTag(name));
    tag.set("gold", new IntTag(1234));
    final ListTag mods = new ListTag();
    final MapTag mod = new MapTag();
    mod.set("saveName", new StringTag("belongs to a mod"));
    mods.add(mod);
    tag.set("modData", mods);

    final FileData data = new ExpandableFileData(0x10);
    final IntRef offset = new IntRef();
    data.writeInt(offset, SaveVersion.V10.code);
    tag.serialize(data, offset);
    return bytes(data, offset);
  }

  private static byte[] ascii(final SaveVersion version, final String name) {
    final FileData data = new ExpandableFileData(0x10);
    final IntRef offset = new IntRef();
    data.writeInt(offset, version.code);
    data.writeAscii(offset, name);
    data.writeInt(offset, 0x12345678);
    return bytes(data, offset);
  }

  private static byte[] bytes(final FileData data, final IntRef size) {
    final byte[] out = new byte[size.get()];
    data.read(0, out, 0, out.length);
    return out;
  }

  private static MapTag readV10(final Path file) throws IOException {
    final MapTag tag = new MapTag();
    tag.deserialize(new FileData(Files.readAllBytes(file)), new IntRef().set(4));
    return tag;
  }

  private Path write(final String fileName, final byte[] data) throws IOException {
    final Path file = this.dir.resolve(fileName);
    Files.write(file, data);
    Files.setLastModifiedTime(file, OLD_TIME);
    return file;
  }

  private void assertOnlyFile(final Path file) throws IOException {
    try(final Stream<Path> files = Files.list(this.dir)) {
      // Paths ignore case on Windows, where the file can keep its old case
      assertEquals(List.of(file), files.toList());
    }
  }

  @Test
  void renamesTheStoredNameAndKeepsEverythingElse() throws IOException {
    this.write("old_name.dsav", v10("Old Name"));

    final Path renamed = SaveGameScreen.renameSaveFile(this.dir, "old_name", " Before the Boss ");

    this.assertOnlyFile(renamed);
    assertEquals("before_the_boss.dsav", renamed.getFileName().toString());
    assertEquals(OLD_TIME, Files.getLastModifiedTime(renamed));

    final MapTag tag = readV10(renamed);
    assertEquals("Before the Boss", tag.get("saveName").asString().get());
    assertEquals(1234, tag.get("gold").asInt().get());
    assertEquals("belongs to a mod", tag.get("modData").asList().get(0).asMap().get("saveName").asString().get());
    assertArrayEquals(v10("Old Name"), SaveRenamer.withName(Files.readAllBytes(renamed), "Old Name"));
  }

  @Test
  void updatesTheStoredNameWhenTheFilenameStaysTheSame() throws IOException {
    final Path file = this.write("old_name.dsav", v10("Old Name"));

    SaveGameScreen.renameSaveFile(this.dir, "old_name", "OLD name");

    this.assertOnlyFile(file);
    assertEquals("OLD name", readV10(file).get("saveName").asString().get());
    assertEquals(OLD_TIME, Files.getLastModifiedTime(file));
  }

  @Test
  void renamesFilesThatOnlyDifferInCase() throws IOException {
    this.write("Old_Name.dsav", v10("x"));

    final Path renamed = SaveGameScreen.renameSaveFile(this.dir, "Old_Name", "Old Name");

    this.assertOnlyFile(renamed);
    assertEquals("Old Name", readV10(renamed).get("saveName").asString().get());
  }

  @Test
  void usesTheSameFilenameAsNewSaves() throws IOException {
    this.write("a.dsav", v10("A"));

    final Path renamed = SaveGameScreen.renameSaveFile(this.dir, "a", "Seles - Disc 1");

    assertEquals(IoHelper.slugName("Seles - Disc 1") + ".dsav", renamed.getFileName().toString());
  }

  @Test
  void renamesOlderFormats() {
    for(final SaveVersion version : SaveVersion.values()) {
      if(version.ordinal() < SaveVersion.V3.ordinal() || version == SaveVersion.V10) {
        continue;
      }

      final byte[] renamed = SaveRenamer.withName(ascii(version, "Old"), "A longer name");
      assertArrayEquals(ascii(version, "A longer name"), renamed, version.name);

      // An emoji is two characters, but becomes one byte
      final byte[] replaced = SaveRenamer.withName(ascii(version, "Old"), "Caf\u00e9 \ud83d\udc09");
      assertArrayEquals(ascii(version, "Caf? ?"), replaced, version.name);
    }
  }

  @Test
  void leavesSavesWithoutAStoredNameAndDamagedSavesAlone() throws IOException {
    for(final SaveVersion version : new SaveVersion[] {SaveVersion.RETAIL, SaveVersion.V1, SaveVersion.V2}) {
      final byte[] data = ascii(version, "Not a name");
      assertArrayEquals(data, SaveRenamer.withName(data.clone(), "New"), version.name);
    }

    final byte[] damaged = Arrays.copyOf(v10("Old Name"), 7);
    this.write("damaged.dsav", damaged);
    final Path renamed = SaveGameScreen.renameSaveFile(this.dir, "damaged", "Still Damaged");
    this.assertOnlyFile(renamed);
    assertArrayEquals(damaged, Files.readAllBytes(renamed));
    assertArrayEquals("DS".getBytes(StandardCharsets.US_ASCII), SaveRenamer.withName("DS".getBytes(StandardCharsets.US_ASCII), "New"));
  }

  @Test
  void refusesToReplaceAnotherSave() throws IOException {
    final Path source = this.write("one.dsav", v10("One"));
    final Path other = this.write("two.dsav", v10("Two"));

    assertThrows(FileAlreadyExistsException.class, () -> SaveGameScreen.renameSaveFile(this.dir, "one", "Two"));

    assertArrayEquals(v10("One"), Files.readAllBytes(source));
    assertArrayEquals(v10("Two"), Files.readAllBytes(other));
  }
}
