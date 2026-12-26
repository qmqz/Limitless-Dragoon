package legend.game.inventory.screens;

import legend.core.GameEngine;
import legend.core.lang.I18nText;
import legend.core.lang.RawText;
import legend.game.SItem;
import legend.game.characters.CharacterData2c;
import legend.game.i18n.DiscLanguage;
import legend.game.i18n.I18n;
import legend.game.inventory.ItemStack;
import legend.game.inventory.screens.controls.Background;
import legend.game.inventory.screens.controls.Button;
import legend.game.submap.SMap;
import legend.game.types.MessageBoxResult;
import legend.game.types.MessageBoxType;
import legend.game.wmap.WMap;
import legend.game.wmap.WmapStatics;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.SItem.menuStack;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_BACK;
import static legend.game.sound.Audio.playMenuSound;

/** One-shot actions belong to the live field session, never to a saved options preset. */
final class CheatActionsScreen extends VerticalLayoutScreen {
  private static final String KEY = "lod_core.ui.cheats.";
  private record Choice(String name, BooleanSupplier apply) {}

  static void addActions(final OptionsScreen parent) {
    if(!(currentEngineState_8004dd04 instanceof SMap || currentEngineState_8004dd04 instanceof WMap) || gameState_800babc8 == null) return;
    action(parent, "items", () -> menuStack.pushScreen(new CheatActionsScreen("items")));
    action(parent, "equipment", () -> menuStack.pushScreen(new CheatActionsScreen("equipment")));
    action(parent, "recruit", () -> menuStack.pushScreen(new CheatActionsScreen("recruit")));
    if(currentEngineState_8004dd04 instanceof SMap) {
      action(parent, "teleport", () -> menuStack.pushScreen(new CheatActionsScreen("teleport")));
    }
    action(parent, "gold", () -> confirm(I18n.translate(KEY + "gold"), () -> SItem.addGold(10000)));
  }

  private static void action(final OptionsScreen parent, final String key, final Runnable run) {
    final Button button = new Button(new I18nText(KEY + "select"));
    button.setZ(35);
    button.onPressed(run::run);
    parent.addRow(new I18nText(KEY + key), button);
  }

  private CheatActionsScreen(final String page) {
    this.addControl(new Background());
    final List<Choice> choices = new ArrayList<>();
    final var state = gameState_800babc8;
    switch(page) {
      case "items" -> {
        for(final RegistryId id : GameEngine.REGISTRIES.items) {
          final var item = GameEngine.REGISTRIES.items.getEntry(id).get();
          final ItemStack stack = new ItemStack(item);
          if(stack.isEmpty() || item.isProtected(stack)) continue;
          choices.add(new Choice(I18n.translate(stack.getNameTranslationKey()), () -> state.items_2e9.give(item).isEmpty()));
        }
      }
      case "equipment" -> {
        for(final RegistryId id : GameEngine.REGISTRIES.equipment) {
          final var equipment = GameEngine.REGISTRIES.equipment.getEntry(id).get();
          choices.add(new Choice(I18n.translate(equipment.getNameTranslationKey()), () -> SItem.giveEquipment(equipment)));
        }
      }
      case "recruit" -> {
        for(int i = 0; i < state.charData_32c.size(); i++) {
          final int slot = i;
          final CharacterData2c character = state.charData_32c.get(slot);
          if(state.charIds_88.contains(slot) || (character.partyFlags_04 & CharacterData2c.IN_PARTY) != 0) continue;
          choices.add(new Choice(character.getName().get(), () -> {
            if(state.charIds_88.contains(slot) || (character.partyFlags_04 & CharacterData2c.IN_PARTY) != 0) return false;
            character.partyFlags_04 |= CharacterData2c.IN_PARTY | CharacterData2c.CAN_BE_IN_PARTY;
            SItem.cacheCharacterSlots();
            return true;
          }));
        }
      }
      case "teleport" -> {
        final SMap field = (SMap)currentEngineState_8004dd04;
        for(int i = 0; i < WmapStatics.locations_800f0e34.length; i++) {
          if(!field.canTeleportTo(i)) continue;
          final int index = i;
          final var location = WmapStatics.locations_800f0e34[i];
          final String name = WmapStatics.places_800f0234[location.placeIndex_02].name_00;
          if(name == null || name.isBlank()) continue;
          choices.add(new Choice(DiscLanguage.name(DiscLanguage.WORLD_MAP, name).replaceAll("\\s+", " ").trim() + " (" + location.submapCutTo_08 + ")", () -> field.requestTeleport(index)));
        }
        if(!choices.isEmpty()) {
          final Button cancel = new Button(new I18nText(KEY + "cancel"));
          cancel.setZ(35);
          cancel.onPressed(() -> { field.requestTeleport(-1); menuStack.popScreen(); });
          this.addRow(new I18nText(KEY + "teleport"), cancel);
        }
      }
    }

    choices.sort(Comparator.comparing(Choice::name, String.CASE_INSENSITIVE_ORDER));
    if(choices.isEmpty()) this.addRow(new I18nText(KEY + "empty"), null);
    for(final Choice choice : choices) {
      final Button button = new Button(new I18nText(KEY + ("teleport".equals(page) ? "select" : "add")));
      button.setZ(35);
      button.onPressed(() -> {
        if("recruit".equals(page) || "teleport".equals(page)) {
          confirm(choice.name + "\n" + I18n.translate(KEY + page + "_warning"), () -> {
            if(state == gameState_800babc8 && choice.apply.getAsBoolean()) menuStack.popScreen();
            else playMenuSound(40);
          });
        } else if(state == gameState_800babc8 && choice.apply.getAsBoolean()) {
          playMenuSound(2);
          button.setText(new I18nText(KEY + "added"));
        } else {
          menuStack.pushScreen(new MessageBoxScreen(I18n.translate(KEY + "failed"), MessageBoxType.ALERT, result -> {}));
        }
      });
      this.addRow(new RawText(choice.name), button);
    }
    this.addHotkey(new I18nText("lod_core.ui.options.back"), INPUT_ACTION_MENU_BACK, menuStack::popScreen);
  }

  private static void confirm(final String message, final Runnable action) {
    menuStack.pushScreen(new MessageBoxScreen(message + "?", MessageBoxType.CONFIRMATION, result -> {
      if(result == MessageBoxResult.YES) action.run();
    }));
  }
}
