package legend.game.modding.coremod.config;

import legend.core.lang.I18nText;
import legend.core.memory.types.IntRef;
import legend.core.platform.input.ButtonInputActivation;
import legend.core.platform.input.InputAction;
import legend.core.platform.input.InputActivation;
import legend.core.platform.input.InputButton;
import legend.game.SItem;
import legend.game.inventory.screens.KeybindsScreen;
import legend.game.inventory.screens.controls.Button;
import legend.game.modding.coremod.CoreMod;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigEntry;
import legend.game.saves.ConfigStorageLocation;
import legend.game.unpacker.ExpandableFileData;
import legend.game.unpacker.FileData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.RegistryDelegate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static legend.core.GameEngine.REGISTRIES;
import static legend.game.FullScreenEffects.startFadeEffect;
import static legend.lodmod.LodMod.INPUT_ACTION_GENERAL_OPEN_OPTIONS;

public class ControllerKeybindsConfigEntry extends ConfigEntry<Map<RegistryDelegate<InputAction>, List<InputActivation>>> {
  private static final Logger LOGGER = LogManager.getFormatterLogger(ControllerKeybindsConfigEntry.class);

  /** Written after the bindings. Data saved before 1.0.7 ends without it. */
  private static final int VERSION = 1;

  public ControllerKeybindsConfigEntry() {
    super(Map.of(), ConfigStorageLocation.CAMPAIGN, ConfigCategory.CONTROLS, ControllerKeybindsConfigEntry::serializer, ControllerKeybindsConfigEntry::deserializer);

    this.setEditControl((current, configCollection) -> {
      final Button button = new Button(new I18nText(CoreMod.MOD_ID + ".config.controller_keybinds.configure"));
      button.onPressed(() -> button.getScreen().getStack().pushScreen(new KeybindsScreen(configCollection, () -> {
        startFadeEffect(2, 10);
        SItem.menuStack.popScreen();
      })));

      return button;
    });
  }

  @Override
  public boolean availableInBattle() {
    return false;
  }

  private static byte[] serializer(final Map<RegistryDelegate<InputAction>, List<InputActivation>> actionMap) {
    final FileData out = new ExpandableFileData(100);
    final IntRef offset = new IntRef();

    out.writeShort(offset, actionMap.size());

    for(final var e : actionMap.entrySet().stream().sorted(Comparator.comparing(entry -> entry.getKey().getId().toString())).toList()) {
      out.writeRegistryId(offset, e.getKey().getId());
      out.writeByte(offset, e.getValue().size());

      for(final InputActivation activation : e.getValue()) {
        activation.serialize(out, offset);
      }
    }

    out.writeByte(offset, VERSION);

    final byte[] bytes = new byte[offset.get()];
    out.read(0, bytes, 0, offset.get());
    return bytes;
  }

  private static Map<RegistryDelegate<InputAction>, List<InputActivation>> deserializer(final byte[] data) {
    if(data.length >= 1) {
      final Map<RegistryDelegate<InputAction>, List<InputActivation>> out = new HashMap<>();

      final FileData in = new FileData(data);
      final IntRef offset = new IntRef();

      final int actionsSize = in.readUShort(offset);

      for(int actionIndex = 0; actionIndex < actionsSize; actionIndex++) {
        final RegistryDelegate<InputAction> action = REGISTRIES.inputActions.getEntry(in.readRegistryId(offset));

        final int activationsSize = in.readUByte(offset);

        final List<InputActivation> activations = new ArrayList<>();

        if(action.isValid()) {
          out.put(action, activations);
        } else {
          LOGGER.warn("Skipping unknown keybind %s", action.getId());
          // We still need to read the activations so the save loads right
        }

        for(int activationIndex = 0; activationIndex < activationsSize; activationIndex++) {
          activations.add(InputActivation.deserialize(in, offset));
        }
      }

      if(offset.get() >= data.length) {
        addOptionsButton(out);
      }

      return out;
    }

    return Map.of();
  }

  /** Opening the options had no controller button before 1.0.7, so bindings saved back then would hide the new default */
  private static void addOptionsButton(final Map<RegistryDelegate<InputAction>, List<InputActivation>> bindings) {
    List<InputActivation> options = null;

    for(final var entry : bindings.entrySet()) {
      final String id = entry.getKey().getId().toString();
      final boolean hasButton = entry.getValue().stream().anyMatch(ButtonInputActivation.class::isInstance);
      final boolean hasSelect = entry.getValue().stream().anyMatch(activation -> activation instanceof final ButtonInputActivation button && button.button == InputButton.SELECT);

      if(entry.getKey().getId().equals(INPUT_ACTION_GENERAL_OPEN_OPTIONS.getId())) {
        if(hasButton) {
          return;
        }

        options = entry.getValue();
      } else if(hasSelect && (id.contains(":general_") || id.contains(":smap_") || id.contains(":wmap_"))) {
        // The player already uses this button in towns or on the world map
        return;
      }
    }

    if(options != null) {
      options.add(new ButtonInputActivation(InputButton.SELECT));
    }
  }
}
