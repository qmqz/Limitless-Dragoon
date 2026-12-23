package legend.game.saves;

import legend.core.memory.types.IntRef;
import legend.core.tags.StringTag;
import legend.core.tags.Tag;
import legend.game.unpacker.ExpandableFileData;
import legend.game.unpacker.FileData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;

/** Renames a save file together with the name that is stored inside it */
public final class SaveRenamer {
  private SaveRenamer() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(SaveRenamer.class);

  /** The name, or the tags that contain it, come right after the version */
  private static final int NAME_OFFSET = 4;

  /**
   * The old file is only removed once the renamed one is complete, and the modification time is kept because saves are sorted by it.
   */
  public static void rename(final Path source, final Path target, final String newName) throws IOException {
    // The same file can have two names that differ in case
    final boolean sameFile = source.equals(target) || Files.exists(target) && Files.isSameFile(source, target);

    if(!sameFile && Files.exists(target)) {
      throw new FileAlreadyExistsException(target.toString());
    }

    final byte[] oldData = Files.readAllBytes(source);
    final byte[] newData = withName(oldData, newName);

    if(newData == oldData) {
      if(!source.equals(target)) {
        move(source, target);
      }

      return;
    }

    final FileTime modified = Files.getLastModifiedTime(source);

    if(sameFile) {
      SaveManager.writeFileAtomically(source, newData);
      restoreModifiedTime(source, modified);

      if(!source.equals(target)) {
        move(source, target);
      }

      return;
    }

    SaveManager.writeFileAtomically(target, newData);
    restoreModifiedTime(target, modified);

    try {
      Files.delete(source);
    } catch(final IOException e) {
      Files.deleteIfExists(target);
      throw e;
    }
  }

  /** Returns the same array if this save has no name inside it, in which case the filename is its name */
  static byte[] withName(final byte[] bytes, final String newName) {
    if(bytes.length < NAME_OFFSET) {
      return bytes;
    }

    final FileData data = new FileData(bytes);
    final int code = data.readInt(0);

    try {
      if(code == SaveVersion.V10.code) {
        return withTagName(bytes, data, newName);
      }

      for(final SaveVersion version : SaveVersion.values()) {
        if(version.code == code && version.ordinal() >= SaveVersion.V3.ordinal()) {
          return withAsciiName(bytes, data, newName);
        }
      }
    } catch(final RuntimeException e) {
      // Damaged saves are listed by their filename
      LOGGER.warn("Couldn't change the name inside of the save, only renaming the file", e);
    }

    return bytes;
  }

  private static byte[] withAsciiName(final byte[] bytes, final FileData data, final String newName) {
    final IntRef end = new IntRef().set(NAME_OFFSET);
    data.readAscii(end);

    // Characters that aren't ASCII turn into question marks, so the length has to come from the bytes
    final byte[] name = newName.getBytes(StandardCharsets.US_ASCII);
    final byte[] field = new byte[3 + name.length];
    field[0] = (byte)name.length;
    field[1] = (byte)(name.length >>> 8);
    field[2] = (byte)(name.length >>> 16);
    System.arraycopy(name, 0, field, 3, name.length);
    return splice(bytes, NAME_OFFSET, end.get(), field);
  }

  /** Only replaces the bytes of the name, so everything else (including data from mods) stays exactly the same */
  private static byte[] withTagName(final byte[] bytes, final FileData data, final String newName) {
    final IntRef offset = new IntRef().set(NAME_OFFSET);
    final int count = data.readVarInt(offset);

    for(int i = 0; i < count; i++) {
      final int type = data.readVarInt(offset);
      final String key = data.readString(offset);
      final int start = offset.get();
      final Tag tag = Tag.makeTag(type);
      tag.deserialize(data, offset);

      if("saveName".equals(key) && tag instanceof StringTag) {
        final FileData field = new ExpandableFileData(0x20);
        final IntRef size = new IntRef();
        field.writeString(size, newName);
        final byte[] fieldBytes = new byte[size.get()];
        field.read(0, fieldBytes, 0, fieldBytes.length);
        return splice(bytes, start, offset.get(), fieldBytes);
      }
    }

    return bytes;
  }

  private static byte[] splice(final byte[] bytes, final int start, final int end, final byte[] replacement) {
    final byte[] out = new byte[bytes.length - (end - start) + replacement.length];
    System.arraycopy(bytes, 0, out, 0, start);
    System.arraycopy(replacement, 0, out, start, replacement.length);
    System.arraycopy(bytes, end, out, start + replacement.length, bytes.length - end);
    return out;
  }

  private static void restoreModifiedTime(final Path file, final FileTime modified) {
    try {
      Files.setLastModifiedTime(file, modified);
    } catch(final IOException e) {
      LOGGER.warn("Failed to keep the modification time of %s", file, e);
    }
  }

  private static void move(final Path source, final Path target) throws IOException {
    try {
      Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch(final AtomicMoveNotSupportedException ignored) {
      Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }
}
