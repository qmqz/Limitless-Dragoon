package legend.game.debugger;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import legend.game.characters.CharacterTemplate;
import legend.game.inventory.Equipment;
import legend.game.inventory.Good;
import legend.game.inventory.GoodsSource;
import legend.game.inventory.Item;
import legend.game.inventory.ItemStack;
import legend.game.characters.CharacterData2c;
import legend.game.types.Flags;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Comparator;

import static legend.core.GameEngine.REGISTRIES;
import static legend.core.GameEngine.RENDERER;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;

public class GameStateEditorController {

  private static final Logger LOGGER = LogManager.getFormatterLogger(GameStateEditorController.class);

  @FXML
  public ComboBox<Integer> getScriptData;
  @FXML
  public TextField textScriptData;
  @FXML
  public ComboBox<Integer> getParty;
  @FXML
  public TextField textParty;
  @FXML
  public TextField textGold;
  @FXML
  public TextField textChapter;
  @FXML
  public TextField textStardust;
  @FXML
  public TextField textTimestamp;
  @FXML
  public TextField textSubmapScene;
  @FXML
  public TextField textSubmapCut;
  @FXML
  public TextField textScriptEngine1;
  @FXML
  public TextField textScriptEngine2;
  @FXML
  public TextField textScriptEngine3;
  @FXML
  public ComboBox<Integer> getScriptFlags1;
  @FXML
  public TextField textScriptFlags1;
  @FXML
  public ComboBox<Integer> getScriptFlags2;
  @FXML
  public TextField textScriptFlags2;
  @FXML
  public ComboBox<Integer> getData2;
  @FXML
  public TextField textData2;
  @FXML
  public ComboBox<Integer> getData3;
  @FXML
  public TextField textData3;
  @FXML
  public ComboBox<Good> goodsList;
  @FXML
  public ComboBox<Integer> getData4;
  @FXML
  public TextField textData4;
  @FXML
  public ComboBox<Integer> getChestFlags;
  @FXML
  public TextField textChestFlags;
  @FXML
  public ComboBox<Equipment> equipmentList;
  @FXML
  public ComboBox<Item> itemList;
  @FXML
  public ComboBox<CharacterData2c> getCharacter;
  @FXML
  public TextField textPathIndex;
  @FXML
  public TextField textDotIndex;
  @FXML
  public TextField textDotOffset;
  @FXML
  public TextField textFacing;
  @FXML
  public TextField textAreaIndex;

  public void initialize() {
    for(int i = 0; i < 0x20; i++) {
      this.getScriptData.getItems().add(i);
    }
    this.getScriptData.getSelectionModel().select(0);
    this.getScriptData();

    this.initParty();

    this.textGold.setText(String.valueOf(gameState_800babc8.gold_94));
    this.textChapter.setText(String.valueOf(gameState_800babc8.chapterIndex_98));
    this.textStardust.setText(String.valueOf(gameState_800babc8.stardust_9c));
    this.textTimestamp.setText(String.valueOf(gameState_800babc8.timestamp_a0));
    this.textSubmapScene.setText(String.valueOf(gameState_800babc8.submapScene_a4));
    this.textSubmapCut.setText(String.valueOf(gameState_800babc8.submapCut_a8));
    this.textScriptEngine1.setText(String.format("%#x", gameState_800babc8._b0));
    this.textScriptEngine2.setText(String.format("%#x", gameState_800babc8.battleCount_b4));
    this.textScriptEngine3.setText(String.format("%#x", gameState_800babc8.turnCount_b8));

    for(int i = 0; i < 0x20; i++) {
      this.getScriptFlags1.getItems().add(i);
    }
    this.getScriptFlags1.getSelectionModel().select(0);
    this.getScriptFlags1();

    for(int i = 0; i < 8; i++) {
      this.getScriptFlags2.getItems().add(i);
    }
    this.getScriptFlags2.getSelectionModel().select(0);
    this.getScriptFlags2();

    for(int i = 0; i < 8; i++) {
      this.getData2.getItems().add(i);
    }
    this.getData2.getSelectionModel().select(0);
    this.getData2();

    for(int i = 0; i < 8; i++) {
      this.getData3.getItems().add(i);
    }
    this.getData3.getSelectionModel().select(0);
    this.getData3();

    this.goodsList.setConverter(new RegistryEntryConverter<>());

    for(final Good good : gameState_800babc8.goods_19c) {
      this.goodsList.getItems().add(good);
    }

    this.goodsList.getItems().sort(Comparator.comparing(e -> e.getRegistryId().toString()));

    if(!this.goodsList.getItems().isEmpty()) {
      this.goodsList.getSelectionModel().select(0);
    }

    for(int i = 0; i < 8; i++) {
      this.getData4.getItems().add(i);
    }
    this.getData4.getSelectionModel().select(0);
    this.getData4();

    for(int i = 0; i < 8; i++) {
      this.getChestFlags.getItems().add(i);
    }
    this.getChestFlags.getSelectionModel().select(0);
    this.getChestFlags();

    this.equipmentList.setConverter(new RegistryEntryConverter<>());

    for(final Equipment equipment : gameState_800babc8.equipment_1e8) {
      this.equipmentList.getItems().add(equipment);
    }

    if(!this.equipmentList.getItems().isEmpty()) {
      this.equipmentList.getSelectionModel().select(0);
    }

    this.itemList.setConverter(new RegistryEntryConverter<>());

    for(final ItemStack item : gameState_800babc8.items_2e9) {
      this.itemList.getItems().add(item.getItem());
    }

    if(!this.itemList.getItems().isEmpty()) {
      this.itemList.getSelectionModel().select(0);
    }

    this.getCharacter.setConverter(new CharacterConverter());
    for(final CharacterData2c character : gameState_800babc8.charData_32c) {
      this.getCharacter.getItems().add(character);
    }
    if(!this.getCharacter.getItems().isEmpty()) {
      this.getCharacter.getSelectionModel().select(0);
    }

    this.textPathIndex.setText(String.format("%#x", gameState_800babc8.pathIndex_4d8));
    this.textDotIndex.setText(String.format("%#x", gameState_800babc8.dotIndex_4da));
    this.textDotOffset.setText(String.valueOf(gameState_800babc8.dotOffset_4dc));
    this.textFacing.setText(String.valueOf(gameState_800babc8.facing_4dd));
    this.textAreaIndex.setText(String.format("%#x", gameState_800babc8.directionalPathIndex_4de));
  }

  private int parseHexOrDec(final String inputText, final int oldValue) {
    int newValue;
    try {
      newValue = inputText.toUpperCase().trim().startsWith("0X") ? (int)Long.parseLong(inputText.toUpperCase().trim().substring(2), 16) : Integer.parseInt(inputText);
    } catch(final NumberFormatException e) {
      newValue = oldValue;
      LOGGER.warn("Bad value entered: %s. Restoring previous value: %d", inputText, newValue);
    }

    return newValue;
  }

  private int parseInt(final String inputText, final int oldValue) {
    try {
      return Integer.parseInt(inputText.trim());
    } catch(final NumberFormatException e) {
      LOGGER.warn("Bad value entered: %s. Restoring previous value: %d", inputText, oldValue);
      return oldValue;
    }
  }

  private float parseFloat(final String inputText, final float oldValue) {
    try {
      return Float.parseFloat(inputText.trim());
    } catch(final NumberFormatException e) {
      LOGGER.warn("Bad value entered: %s. Restoring previous value: %s", inputText, oldValue);
      return oldValue;
    }
  }

  private void parseHexOrDec(final String inputText, final int index, final Flags gameStateData) {
    if(index < 0 || index >= gameStateData.count()) {
      return;
    }

    int newValue;
    try {
      newValue = inputText.toUpperCase().trim().startsWith("0X") ? (int)Long.parseLong(inputText.toUpperCase().trim().substring(2), 16) : Integer.parseInt(inputText);
    } catch(final NumberFormatException e) {
      newValue = gameStateData.getRaw(index);
      LOGGER.warn("Bad value entered: %s. Restoring previous value: %d", inputText, newValue);
    }

    gameStateData.setRaw(index, newValue);
  }

  @FXML
  public void getScriptData() {
    final int index = this.getScriptData.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8.scriptData_08.length) {
      this.textScriptData.setText("");
      return;
    }

    this.textScriptData.setText(String.format("%#x", gameState_800babc8.scriptData_08[index]));
  }

  @FXML
  public void setScriptData() {
    final int index = this.getScriptData.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textScriptData.getText();
    RENDERER.addTask(() -> {
      if(index < gameState_800babc8.scriptData_08.length) {
        gameState_800babc8.scriptData_08[index] = this.parseHexOrDec(inputText, gameState_800babc8.scriptData_08[index]);
      }
    });
  }

  private void initParty() {
    this.getParty.getItems().clear();

    for(int i = 0; i < gameState_800babc8.charIds_88.size(); i++) {
      this.getParty.getItems().add(i);
    }

    if(!this.getParty.getItems().isEmpty()) {
      this.getParty.getSelectionModel().select(0);
    }
    this.getParty();
  }

  @FXML
  public void getParty() {
    final int charSlot = this.getParty.getSelectionModel().getSelectedIndex();
    if(charSlot < 0 || charSlot >= gameState_800babc8.charIds_88.size()) {
      this.textParty.setText("");
      return;
    }

    this.textParty.setText(String.valueOf(gameState_800babc8.charIds_88.getInt(charSlot)));
  }

  @FXML
  public void setParty() {
    final int charSlot = this.getParty.getSelectionModel().getSelectedIndex();
    if(charSlot < 0) {
      return;
    }

    final String inputText = this.textParty.getText();
    RENDERER.addTask(() -> {
      if(charSlot < gameState_800babc8.charIds_88.size()) {
        gameState_800babc8.charIds_88.set(charSlot, this.parseInt(inputText, gameState_800babc8.charIds_88.getInt(charSlot)));
      }
    });
  }

  @FXML
  public void addParty() {
    RENDERER.addTask(() -> {
      gameState_800babc8.charIds_88.add(0);
      Platform.runLater(() -> {
        this.initParty();
        if(!this.getParty.getItems().isEmpty()) {
          this.getParty.getSelectionModel().select(this.getParty.getItems().size() - 1);
        }
        this.getParty();
      });
    });
  }

  @FXML
  public void removeParty() {
    final int charSlot = this.getParty.getSelectionModel().getSelectedIndex();
    if(charSlot < 0) {
      return;
    }

    RENDERER.addTask(() -> {
      if(charSlot < gameState_800babc8.charIds_88.size()) {
        gameState_800babc8.charIds_88.removeInt(charSlot);
        Platform.runLater(this::initParty);
      }
    });
  }

  @FXML
  public void getGold() {
    this.textGold.setText(String.valueOf(gameState_800babc8.gold_94));
  }

  @FXML
  public void setGold() {
    final String inputText = this.textGold.getText();
    RENDERER.addTask(() -> gameState_800babc8.gold_94 = this.parseInt(inputText, gameState_800babc8.gold_94));
  }

  @FXML
  public void getChapter() {
    this.textChapter.setText(String.valueOf(gameState_800babc8.chapterIndex_98));
  }

  @FXML
  public void setChapter() {
    final String inputText = this.textChapter.getText();
    RENDERER.addTask(() -> gameState_800babc8.chapterIndex_98 = this.parseInt(inputText, gameState_800babc8.chapterIndex_98));
  }

  @FXML
  public void getStardust() {
    this.textStardust.setText(String.valueOf(gameState_800babc8.stardust_9c));
  }

  @FXML
  public void setStardust() {
    final String inputText = this.textStardust.getText();
    RENDERER.addTask(() -> gameState_800babc8.stardust_9c = this.parseInt(inputText, gameState_800babc8.stardust_9c));
  }

  @FXML
  public void getTimestamp() {
    this.textTimestamp.setText(String.valueOf(gameState_800babc8.timestamp_a0));
  }

  @FXML
  public void setTimestamp() {
    final String inputText = this.textTimestamp.getText();
    RENDERER.addTask(() -> gameState_800babc8.timestamp_a0 = this.parseInt(inputText, gameState_800babc8.timestamp_a0));
  }

  @FXML
  public void getSubmapScene() {
    this.textSubmapScene.setText(String.valueOf(gameState_800babc8.submapScene_a4));
  }

  @FXML
  public void setSubmapScene() {
    final String inputText = this.textSubmapScene.getText();
    RENDERER.addTask(() -> gameState_800babc8.submapScene_a4 = this.parseInt(inputText, gameState_800babc8.submapScene_a4));
  }

  @FXML
  public void getSubmapCut() {
    this.textSubmapCut.setText(String.valueOf(gameState_800babc8.submapCut_a8));
  }

  @FXML
  public void setSubmapCut() {
    final String inputText = this.textSubmapCut.getText();
    RENDERER.addTask(() -> gameState_800babc8.submapCut_a8 = this.parseInt(inputText, gameState_800babc8.submapCut_a8));
  }

  @FXML
  public void getScriptEngine1() {
    this.textScriptEngine1.setText(String.format("%#x", gameState_800babc8._b0));
  }

  @FXML
  public void setScriptEngine1() {
    final String inputText = this.textScriptEngine1.getText();
    RENDERER.addTask(() -> gameState_800babc8._b0 = this.parseHexOrDec(inputText, gameState_800babc8._b0));
  }

  @FXML
  public void getScriptEngine2() {
    this.textScriptEngine2.setText(String.format("%#x", gameState_800babc8.battleCount_b4));
  }

  @FXML
  public void setScriptEngine2() {
    final String inputText = this.textScriptEngine2.getText();
    RENDERER.addTask(() -> gameState_800babc8.battleCount_b4 = this.parseHexOrDec(inputText, gameState_800babc8.battleCount_b4));
  }

  @FXML
  public void getScriptEngine3() {
    this.textScriptEngine3.setText(String.format("%#x", gameState_800babc8.turnCount_b8));
  }

  @FXML
  public void setScriptEngine3() {
    final String inputText = this.textScriptEngine3.getText();
    RENDERER.addTask(() -> gameState_800babc8.turnCount_b8 = this.parseHexOrDec(inputText, gameState_800babc8.turnCount_b8));
  }

  @FXML
  public void getScriptFlags1() {
    final int index = this.getScriptFlags1.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8.scriptFlags2_bc.count()) {
      this.textScriptFlags1.setText("");
      return;
    }

    this.textScriptFlags1.setText(String.format("%#x", gameState_800babc8.scriptFlags2_bc.getRaw(index)));
  }

  @FXML
  public void setScriptFlags1() {
    final int index = this.getScriptFlags1.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textScriptFlags1.getText();
    RENDERER.addTask(() -> this.parseHexOrDec(inputText, index, gameState_800babc8.scriptFlags2_bc));
  }

  @FXML
  public void getScriptFlags2() {
    final int index = this.getScriptFlags2.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8.scriptFlags1_13c.count()) {
      this.textScriptFlags2.setText("");
      return;
    }

    this.textScriptFlags2.setText(String.format("%#x", gameState_800babc8.scriptFlags1_13c.getRaw(index)));
  }

  @FXML
  public void setScriptFlags2() {
    final int index = this.getScriptFlags2.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textScriptFlags2.getText();
    RENDERER.addTask(() -> this.parseHexOrDec(inputText, index, gameState_800babc8.scriptFlags1_13c));
  }

  @FXML
  public void getData2() {
    final int index = this.getData2.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8.wmapFlags_15c.count()) {
      this.textData2.setText("");
      return;
    }

    this.textData2.setText(String.format("%#x", gameState_800babc8.wmapFlags_15c.getRaw(index)));
  }

  @FXML
  public void setData2() {
    final int index = this.getData2.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textData2.getText();
    RENDERER.addTask(() -> this.parseHexOrDec(inputText, index, gameState_800babc8.wmapFlags_15c));
  }

  @FXML
  public void getData3() {
    final int index = this.getData3.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8.visitedLocations_17c.count()) {
      this.textData3.setText("");
      return;
    }

    this.textData3.setText(String.format("%#x", gameState_800babc8.visitedLocations_17c.getRaw(index)));
  }

  @FXML
  public void setData3() {
    final int index = this.getData3.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textData3.getText();
    RENDERER.addTask(() -> this.parseHexOrDec(inputText, index, gameState_800babc8.visitedLocations_17c));
  }

  @FXML
  public void giveGood() throws Exception {
    final RegistrySelector selector = new RegistrySelector(REGISTRIES.goods, this::goodSelectorOnSelect, this::goodSelectorOnCancel);
    selector.start(new Stage());
  }

  private void goodSelectorOnSelect(final Good good) {
    if(good == null) {
      return;
    }

    RENDERER.addTask(() -> {
      gameState_800babc8.goods_19c.give(good, GoodsSource.DEBUGGER);
      Platform.runLater(() -> {
        if(!this.goodsList.getItems().contains(good)) {
          this.goodsList.getItems().add(good);
        }

        this.goodsList.getItems().sort(Comparator.comparing(e -> e.getRegistryId().toString()));
        this.goodsList.getSelectionModel().select(good);
      });
    });
  }

  private void goodSelectorOnCancel() {

  }

  @FXML
  public void takeGood() {
    final Good good = this.goodsList.getValue();
    if(good == null) {
      return;
    }

    RENDERER.addTask(() -> {
      gameState_800babc8.goods_19c.take(good);
      Platform.runLater(() -> this.goodsList.getItems().remove(good));
    });
  }

  @FXML
  public void getData4() {
    final int index = this.getData4.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8._1a4.length) {
      this.textData4.setText("");
      return;
    }

    this.textData4.setText(String.format("%#x", gameState_800babc8._1a4[index]));
  }

  @FXML
  public void setData4() {
    final int index = this.getData4.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textData4.getText();
    RENDERER.addTask(() -> {
      if(index < gameState_800babc8._1a4.length) {
        gameState_800babc8._1a4[index] = this.parseHexOrDec(inputText, gameState_800babc8._1a4[index]);
      }
    });
  }

  @FXML
  public void getChestFlags() {
    final int index = this.getChestFlags.getSelectionModel().getSelectedIndex();
    if(index < 0 || index >= gameState_800babc8.chestFlags_1c4.length) {
      this.textChestFlags.setText("");
      return;
    }

    this.textChestFlags.setText(String.format("%#x", gameState_800babc8.chestFlags_1c4[index]));
  }

  @FXML
  public void setChestFlags() {
    final int index = this.getChestFlags.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    final String inputText = this.textChestFlags.getText();
    RENDERER.addTask(() -> {
      if(index < gameState_800babc8.chestFlags_1c4.length) {
        gameState_800babc8.chestFlags_1c4[index] = this.parseHexOrDec(inputText, gameState_800babc8.chestFlags_1c4[index]);
      }
    });
  }

  @FXML
  public void giveEquipment() throws Exception {
    final RegistrySelector selector = new RegistrySelector(REGISTRIES.equipment, this::equipmentSelectorOnSelect, this::equipmentSelectorOnCancel);
    selector.start(new Stage());
  }

  private void equipmentSelectorOnSelect(final Equipment equipment) {
    if(equipment == null) {
      return;
    }

    RENDERER.addTask(() -> {
      gameState_800babc8.equipment_1e8.add(equipment);
      Platform.runLater(() -> {
        this.equipmentList.getItems().add(equipment);
        this.equipmentList.getSelectionModel().select(this.equipmentList.getItems().size() - 1);
      });
    });
  }

  private void equipmentSelectorOnCancel() {

  }

  @FXML
  public void takeEquipment() {
    final int index = this.equipmentList.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    RENDERER.addTask(() -> {
      if(index < gameState_800babc8.equipment_1e8.size()) {
        gameState_800babc8.equipment_1e8.remove(index);
        Platform.runLater(() -> {
          if(index < this.equipmentList.getItems().size()) {
            this.equipmentList.getItems().remove(index);
          }
        });
      }
    });
  }

  @FXML
  public void giveItem() throws Exception {
    final RegistrySelector selector = new RegistrySelector(REGISTRIES.items, this::itemSelectorOnSelect, this::itemSelectorOnCancel);
    selector.start(new Stage());
  }

  private void itemSelectorOnSelect(final Item item) {
    if(item == null) {
      return;
    }

    RENDERER.addTask(() -> {
      gameState_800babc8.items_2e9.give(new ItemStack(item), true);
      Platform.runLater(() -> {
        this.itemList.getItems().add(item);
        this.itemList.getSelectionModel().select(this.itemList.getItems().size() - 1);
      });
    });
  }

  private void itemSelectorOnCancel() {

  }

  @FXML
  public void takeItem() {
    final int index = this.itemList.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    RENDERER.addTask(() -> {
      if(index < gameState_800babc8.items_2e9.getSize()) {
        final ItemStack stack = gameState_800babc8.items_2e9.get(index);
        if(stack != null) {
          gameState_800babc8.items_2e9.takeFromSlot(index, stack.getSize());
        }
        Platform.runLater(() -> {
          if(index < this.itemList.getItems().size()) {
            this.itemList.getItems().remove(index);
          }
        });
      }
    });
  }

  @FXML
  public void editCharacter() throws Exception {
    final int id = this.getCharacter.getSelectionModel().getSelectedIndex();
    if(id < 0 || id >= gameState_800babc8.charData_32c.size()) {
      return;
    }

    final CharacterEditor charEditor = new CharacterEditor(gameState_800babc8.charData_32c.get(id));
    charEditor.start(new Stage());
  }

  @FXML
  public void addCharacter() throws Exception {
    final RegistrySelector selector = new RegistrySelector(REGISTRIES.characterTemplates, this::characterSelectorOnSelect, this::characterSelectorOnCancel);
    selector.start(new Stage());
  }

  @FXML
  public void removeCharacter() {
    final int index = this.getCharacter.getSelectionModel().getSelectedIndex();
    if(index < 0) {
      return;
    }

    RENDERER.addTask(() -> {
      if(index < gameState_800babc8.charData_32c.size()) {
        gameState_800babc8.charData_32c.remove(index);
        gameState_800babc8.charIds_88.removeIf(i -> i == index);
        Platform.runLater(() -> {
          if(index < this.getCharacter.getItems().size()) {
            this.getCharacter.getItems().remove(index);
          }
        });
      }
    });
  }

  private void characterSelectorOnSelect(final CharacterTemplate template) {
    if(template == null) {
      return;
    }

    RENDERER.addTask(() -> {
      final CharacterData2c character = template.make(gameState_800babc8);
      gameState_800babc8.addCharacter(character);
      Platform.runLater(() -> {
        this.getCharacter.getItems().add(character);
        this.getCharacter.getSelectionModel().select(this.getCharacter.getItems().size() - 1);
      });
    });
  }

  private void characterSelectorOnCancel() {

  }

  @FXML
  public void getPathIndex() {
    this.textPathIndex.setText(String.format("%#x", gameState_800babc8.pathIndex_4d8));
  }

  @FXML
  public void setPathIndex() {
    final String inputText = this.textPathIndex.getText();
    RENDERER.addTask(() -> gameState_800babc8.pathIndex_4d8 = this.parseHexOrDec(inputText, gameState_800babc8.pathIndex_4d8));
  }

  @FXML
  public void getDotIndex() {
    this.textDotIndex.setText(String.format("%#x", gameState_800babc8.dotIndex_4da));
  }

  @FXML
  public void setDotIndex() {
    final String inputText = this.textDotIndex.getText();
    RENDERER.addTask(() -> gameState_800babc8.dotIndex_4da = this.parseHexOrDec(inputText, gameState_800babc8.dotIndex_4da));
  }

  @FXML
  public void getDotOffset() {
    this.textDotOffset.setText(String.valueOf(gameState_800babc8.dotOffset_4dc));
  }

  @FXML
  public void setDotOffset() {
    final String inputText = this.textDotOffset.getText();
    RENDERER.addTask(() -> gameState_800babc8.dotOffset_4dc = this.parseFloat(inputText, gameState_800babc8.dotOffset_4dc));
  }

  @FXML
  public void getFacing() {
    this.textFacing.setText(String.valueOf(gameState_800babc8.facing_4dd));
  }

  @FXML
  public void setFacing() {
    final String inputText = this.textFacing.getText();
    RENDERER.addTask(() -> gameState_800babc8.facing_4dd = this.parseInt(inputText, gameState_800babc8.facing_4dd));
  }

  @FXML
  public void getAreaIndex() {
    this.textAreaIndex.setText(String.format("%#x", gameState_800babc8.directionalPathIndex_4de));
  }

  @FXML
  public void setAreaIndex() {
    final String inputText = this.textAreaIndex.getText();
    RENDERER.addTask(() -> gameState_800babc8.directionalPathIndex_4de = this.parseHexOrDec(inputText, gameState_800babc8.directionalPathIndex_4de));
  }

  private static class CharacterConverter extends StringConverter<CharacterData2c> {
    @Override
    public String toString(final CharacterData2c t) {
      if(t == null) {
        return "";
      }

      return t.getName().get();
    }

    @Override
    public CharacterData2c fromString(final String s) {
      return null;
    }
  }

}
