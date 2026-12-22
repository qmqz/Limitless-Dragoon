package legend;

import discord.DiscordRichPresence;
import legend.core.Updater;
import legend.game.Scus94491BpeSegment_8004;
import legend.game.scripting.FlowControl;
import legend.game.scripting.RunningScript;
import legend.game.scripting.ScriptSubfuncRegistry;
import legend.game.tim.Tim;
import legend.game.unpacker.DirectoryEntry;
import legend.game.unpacker.FileData;
import legend.game.unpacker.PathNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FollowUpWiringTest {
  private static final String UPDATE_REPO_PROPERTY = "limitlessdragoon.updateRepo";

  @AfterEach
  void clearUpdateRepoProperty() {
    System.clearProperty(UPDATE_REPO_PROPERTY);
  }

  @Test
  void updaterDefaultsToForkReleasesUrl() {
    System.clearProperty(UPDATE_REPO_PROPERTY);
    assertEquals("qmqz/Limitless-Dragoon", Updater.DEFAULT_UPDATE_REPO);
    final String env = System.getenv("LIMITLESS_DRAGOON_UPDATE_REPO");
    if(env == null) {
      assertEquals("https://api.github.com/repos/qmqz/Limitless-Dragoon/releases", Updater.resolveUpdateUrl());
    }
  }

  @Test
  void updaterRespectsOverrideDisableAndValidation() {
    System.setProperty(UPDATE_REPO_PROPERTY, "example-org/custom-fork");
    assertEquals("https://api.github.com/repos/example-org/custom-fork/releases", Updater.resolveUpdateUrl());

    System.setProperty(UPDATE_REPO_PROPERTY, "");
    assertNull(Updater.resolveUpdateUrl());

    System.setProperty(UPDATE_REPO_PROPERTY, "off");
    assertNull(Updater.resolveUpdateUrl());

    System.setProperty(UPDATE_REPO_PROPERTY, "NONE");
    assertNull(Updater.resolveUpdateUrl());

    System.setProperty(UPDATE_REPO_PROPERTY, "invalid-repo");
    assertNull(Updater.resolveUpdateUrl());

    System.setProperty(UPDATE_REPO_PROPERTY, "../evil");
    assertNull(Updater.resolveUpdateUrl());
  }

  @Test
  void discordDefaultsUseLimitlessDragoonApp() {
    assertEquals(1584857546529972236L, DiscordRichPresence.DEFAULT_APP_ID);
    assertEquals("", DiscordRichPresence.DEFAULT_LARGE_IMAGE_URL);
    assertEquals("limitlessdragoon.discord.appId", DiscordRichPresence.APP_ID_PROPERTY);
    assertEquals("LIMITLESS_DRAGOON_DISCORD_APP_ID", DiscordRichPresence.APP_ID_ENV);
  }

  @Test
  void scriptFunctionDispatchesRegisteredDynamicSubfunc() {
    final int dynamicId = 1500;
    final Function<RunningScript, FlowControl> fn = script -> FlowControl.CONTINUE;
    ScriptSubfuncRegistry.GLOBAL.registerOrOverride(dynamicId, fn);
    try {
      assertSame(fn, Scus94491BpeSegment_8004.getScriptFunction(dynamicId));
    } finally {
      ScriptSubfuncRegistry.GLOBAL.unregister(dynamicId);
    }
    assertNull(Scus94491BpeSegment_8004.getScriptFunction(dynamicId));
  }

  @Test
  void pathNodeFlagsAreThreadSafeConcurrentKeySet() {
    final PathNode node = new PathNode("/root", "root", null, null);
    assertInstanceOf(ConcurrentHashMap.KeySetView.class, node.flags);
    node.flags.add("visited");
    assertEquals(1, node.flags.size());
  }

  @Test
  void directoryEntryMasksUnsignedEntryAndNameLength() {
    final int nameLength = 130;
    final byte[] data = new byte[33 + nameLength];
    data[0] = (byte)164; // unsigned >= 128
    data[25] = 0x0;      // file, not directory
    data[32] = (byte)nameLength;
    final byte[] nameBytes = "A".repeat(nameLength).getBytes(StandardCharsets.US_ASCII);
    System.arraycopy(nameBytes, 0, data, 33, nameLength);

    final DirectoryEntry entry = DirectoryEntry.fromArray(null, data, 0);
    assertEquals(164, entry.entryLength());
    assertEquals(nameLength, entry.name().length());
  }

  @Test
  void timAcceptsTimPxlAndCltMagicsAndRejectsInvalid() {
    for(final int magic : new int[] {Tim.MAGIC, Tim.PXL_MAGIC, Tim.CLT_MAGIC}) {
      final byte[] bytes = new byte[0x18];
      bytes[0] = (byte)magic;
      bytes[8] = 0x10; // block size
      final Tim tim = new Tim(new FileData(bytes));
      assertEquals(0x14, tim.getImageOffset());
    }

    final byte[] bad = new byte[0x18];
    bad[0] = 0x20;
    assertThrows(IllegalArgumentException.class, () -> new Tim(new FileData(bad)));
  }
}
