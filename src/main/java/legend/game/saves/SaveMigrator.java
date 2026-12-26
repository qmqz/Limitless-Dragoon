package legend.game.saves;

import legend.core.memory.types.IntRef;
import legend.core.tags.BoolTag;
import legend.core.tags.FloatTag;
import legend.core.tags.IntTag;
import legend.core.tags.ListTag;
import legend.core.tags.MapTag;
import legend.core.tags.Tag;
import legend.game.types.EquipmentSlot;
import legend.game.unpacker.FileData;
import legend.lodmod.LodMod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.Registry;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.util.Map;

import static legend.lodmod.LodEngineStateTypes.SUBMAP;
import static legend.lodmod.LodEngineStateTypes.WORLD_MAP;

public final class SaveMigrator {
  private SaveMigrator() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(SaveMigrator.class);

  private static final int WMAP_SAVE_VERSION_1 = 'V' | '1' << 8;
  private static final int SMAP_SAVE_VERSION_2 = 'V' | '2' << 8;

  // V4–V9 use named slots. Consume both fields even when the slot belongs
  // to another build, otherwise all subsequent character data shifts.
  public static void readEquipmentSlot(final FileData data, final IntRef offset, final Map<EquipmentSlot, RegistryId> equipment) {
    final String name = data.readAscii(offset);
    final RegistryId id = data.readRegistryId(offset);
    if(id != null) {
      try {
        equipment.put(EquipmentSlot.valueOf(name), id);
      } catch(final IllegalArgumentException e) {
        LOGGER.warn("Skipping unknown equipment slot %s", name);
      }
    }
  }

  // Dragoon Modifier uses retail templates with its own namespace. Resolve
  // each ID when its registry is ready (items aren't loaded on the title screen).
  public static RegistryId resolveId(final Registry<?> registry, final RegistryId id) {
    if(id != null && "dragoon_modifier".equals(id.modId()) && !registry.hasEntry(id)) {
      final RegistryId retail = LodMod.id(id.entryId());
      if(registry.hasEntry(retail)) {
        return retail;
      }
    }
    return id;
  }

  public static Tag upgradeEngineStateData(final RegistryId engineStateTypeId, final FileData data, final int fallbackScene, final int fallbackCut) {
    final MapTag tag = new MapTag();

    if(engineStateTypeId.equals(WORLD_MAP.getId())) {
      // no data - legacy saves
      if(data.size() == 0) {
        return tag;
      }

      if(data.size() < 10) {
        LOGGER.warn("Failed to load WMAP data for save");
        return tag;
      }

      final IntRef offset = new IntRef();
      final int version = data.readUShort(offset);

      if(version != WMAP_SAVE_VERSION_1) {
        LOGGER.warn("Unknown WMAP save data version");
        return tag;
      }

      tag.set("pathIndex", new IntTag(data.readUShort(offset)));
      tag.set("dotIndex", new IntTag(data.readUShort(offset)));
      tag.set("dotOffset", new FloatTag(data.readUByte(offset)));
      tag.set("facing", new IntTag(data.readByte(offset)));
      tag.set("directionalPathIndex", new IntTag(data.readUShort(offset)));
    } else if(engineStateTypeId.equals(SUBMAP.getId())) {
      // no data - legacy saves
      if(data.size() == 0) {
        tag.set("scene", new IntTag(fallbackScene));
        tag.set("cut", new IntTag(fallbackCut));
        return tag;
      }

      if(data.size() < 11) {
        LOGGER.warn("Failed to load SMAP data for save");
        return tag;
      }

      final IntRef offset = new IntRef();
      final int version = data.readUShort(offset);

      tag.set("scene", new IntTag(data.readInt(offset)));
      tag.set("cut", new IntTag(data.readInt(offset)));
      tag.set("indicatorsDisabled", new BoolTag(data.readBool(offset)));

      if(version == SMAP_SAVE_VERSION_2 && offset.get() + 4 <= data.size()) {
        final ListTag primaryPartyBackupTag = new ListTag();
        tag.set("primaryPartyBackup", primaryPartyBackupTag);

        final int rawCount = data.readInt(offset);
        final int maxCount = (data.size() - offset.get()) / 4;
        final int count = Math.max(0, Math.min(rawCount, maxCount));
        for(int i = 0; i < count; i++) {
          primaryPartyBackupTag.add(new IntTag(data.readInt(offset)));
        }
      }
    }

    return tag;
  }
}
