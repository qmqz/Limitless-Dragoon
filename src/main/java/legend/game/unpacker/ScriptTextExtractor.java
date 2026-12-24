package legend.game.unpacker;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Finds the text that a script puts in textboxes */
final class ScriptTextExtractor {
  private ScriptTextExtractor() { }

  static final int TEXT_END = 0xa0ff;
  private static final int LINE_BREAK = 0xa1ff;
  private static final int ACTION_NAME = 0xc000;

  private static final int CALL_OP = 0x38;
  private static final int INLINE_PARAM = 0x9;
  private static final int TABLE_BY_STORAGE_PARAM = 0xb;
  private static final int INLINE_INDEXED_PARAM = 0x13;
  private static final int TABLE_BY_CONSTANT_PARAM = 0x14;
  private static final int MAX_TEXT_LENGTH = 4000;
  private static final int MAX_TABLE_LENGTH = 2000;

  /**
   * All text that one script call can show. Calls that use a table have multiple texts, and calls can share a table.
   * Tables have no length, so there can be meaningless texts after the real ones.
   * Texts are null if they are not valid.
   */
  record TextCall(int function, int paramType, List<char[]> texts) { }

  /** Calls are in the order that they appear in the script, so they can be matched to those of a different release of the same script */
  static List<TextCall> extract(final FileData script) {
    final int opCount = script.size() / 4;
    final List<TextCall> calls = new ArrayList<>();

    for(int i = 0; i < opCount; i++) {
      final int op = script.readInt(i * 4);
      final int paramCount = op >>> 8 & 0xff;

      if((op & 0xff) != CALL_OP || paramCount == 0 || paramCount != getTextFunctionParamCount(op >>> 16)) {
        continue;
      }

      final int paramOffset = getLastParam(script, i + 1, paramCount, opCount);

      if(paramOffset == -1) {
        continue;
      }

      final int param = script.readInt(paramOffset * 4);
      final int type = param >>> 24;
      final int target = i + (short)param + (type == INLINE_INDEXED_PARAM ? param >>> 16 & 0xff : 0);

      final List<char[]> texts;
      if(type == INLINE_PARAM || type == INLINE_INDEXED_PARAM) {
        texts = readSingle(script, target, opCount);
      } else if(type == TABLE_BY_STORAGE_PARAM || type == TABLE_BY_CONSTANT_PARAM) {
        texts = readTable(script, target, opCount);
      } else {
        texts = List.of();
      }

      calls.add(new TextCall(op >>> 16, type, texts));
    }

    return calls;
  }

  /** The text is always the last param. Some params use a second word, see ScriptState#parseParam. */
  private static int getLastParam(final FileData script, final int firstParam, final int paramCount, final int opCount) {
    int offset = firstParam;

    for(int i = 0; i < paramCount - 1 && offset < opCount; i++) {
      offset += switch(script.readInt(offset * 4) >>> 24) {
        case 0x1, 0xc, 0x15, 0x16, 0x17 -> 2;
        default -> 1;
      };
    }

    return offset < opCount ? offset : -1;
  }

  private static int getTextFunctionParamCount(final int function) {
    return switch(function) {
      case 194 -> 3;
      case 198 -> 6;
      case 200 -> 7;
      default -> -1;
    };
  }

  private static List<char[]> readSingle(final FileData script, final int offset, final int opCount) {
    final List<char[]> texts = new ArrayList<>(1);
    texts.add(offset >= 0 && offset < opCount ? readText(script, offset * 4) : null);
    return texts;
  }

  private static List<char[]> readTable(final FileData script, final int table, final int opCount) {
    final List<char[]> texts = new ArrayList<>();

    if(table < 0 || table >= opCount) {
      return texts;
    }

    // The table's length is not stored anywhere, but it can't go past the text that it points to. Text can also be before the table.
    int end = MAX_TABLE_LENGTH;

    for(int i = 0; i < end && table + i < opCount; i++) {
      final int entry = script.readInt((table + i) * 4);

      if(entry == 0 || entry <= -0x4000 || entry >= 0x4000 || table + entry < 0) {
        break;
      }

      if(entry > 0) {
        end = Math.min(end, entry);
      }

      texts.add(readText(script, (table + entry) * 4));
    }

    return texts;
  }

  /** Reads text up to and including the end marker */
  @Nullable
  private static char[] readText(final FileData script, final int start) {
    for(int length = 0; length < MAX_TEXT_LENGTH && start + length * 2 + 1 < script.size(); length++) {
      if(script.readUShort(start + length * 2) == TEXT_END) {
        final char[] text = new char[length + 1];

        for(int i = 0; i < text.length; i++) {
          text[i] = (char)script.readUShort(start + i * 2);
        }

        return text;
      }
    }

    return null;
  }

  static boolean isControlCode(final int code) {
    return code == LINE_BREAK || code >= 0xa000 && code < 0xc100;
  }

  /** Script patches can put the name of an input action in text, it is stored as two characters per code */
  static int getActionNameLength(final int code) {
    return code >= ACTION_NAME && code < ACTION_NAME + 0x100 ? ((code & 0xff) + 1) / 2 : 0;
  }
}
