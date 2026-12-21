package legend.game.inventory.screens;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShopScreenTest {
  @Test
  void calculateStackSellGoldMultipliesUnitPriceByQuantity() {
    assertEquals(150, ShopScreen.calculateStackSellGold(30, 5));
    assertEquals(50, ShopScreen.calculateStackSellGold(50, 1));
    assertEquals(9900, ShopScreen.calculateStackSellGold(100, 99));
  }

  @Test
  void calculateStackSellGoldGuardsNonPositiveAndOverflowValues() {
    assertEquals(0, ShopScreen.calculateStackSellGold(0, 5));
    assertEquals(0, ShopScreen.calculateStackSellGold(-10, 5));
    assertEquals(0, ShopScreen.calculateStackSellGold(50, 0));
    assertEquals(0, ShopScreen.calculateStackSellGold(50, -3));
    assertEquals(ShopScreen.MAX_GOLD, ShopScreen.calculateStackSellGold(Integer.MAX_VALUE, 2));
    assertEquals(ShopScreen.MAX_GOLD, ShopScreen.calculateStackSellGold(1_000_000, 150));
  }

  @Test
  void calculateMaxItemBuyQuantityAccountsForExistingStackRoomWhenInventoryFull() {
    // 32/32 slots full, one existing stack has room for 7 more items, gold allows 20
    assertEquals(7, ShopScreen.calculateMaxItemBuyQuantity(7, 0, 32, 32, 10, 1, 1000, 50));
    // Gold limits purchase below remaining stack capacity
    assertEquals(4, ShopScreen.calculateMaxItemBuyQuantity(7, 0, 32, 32, 10, 1, 200, 50));
    // 32/32 slots full and no remaining capacity in existing stacks
    assertEquals(0, ShopScreen.calculateMaxItemBuyQuantity(0, 0, 32, 32, 10, 1, 1000, 50));
  }

  @Test
  void calculateMaxItemBuyQuantityCombinesExistingStacksEmptyAndFreeSlots() {
    // 31/32 occupied -> 1 free slot (holds 10) + 7 remaining in existing stack = 17
    assertEquals(17, ShopScreen.calculateMaxItemBuyQuantity(7, 0, 31, 32, 10, 1, 5000, 50));
    // 32/32 occupied with 1 EMPTY placeholder slot (holds 10) + 3 remaining = 13
    assertEquals(13, ShopScreen.calculateMaxItemBuyQuantity(3, 1, 32, 32, 10, 1, 5000, 50));
    // Non-stackable items: existing room is 0, 2 free slots hold 2
    assertEquals(2, ShopScreen.calculateMaxItemBuyQuantity(0, 0, 30, 32, 1, 1, 5000, 50));
    // Bundle size 2 with room for 7 items allows buying 3 bundles
    assertEquals(3, ShopScreen.calculateMaxItemBuyQuantity(7, 0, 32, 32, 10, 2, 5000, 50));
  }

  @Test
  void calculateMaxItemBuyQuantityHandlesUnlimitedInventoryFreeItemsAndOverflow() {
    // maxInventorySize == 0 means unlimited slots, capped by gold
    assertEquals(2, ShopScreen.calculateMaxItemBuyQuantity(0, 0, 100, 0, 10, 1, 250, 100));
    // Free items (price == 0) must not divide by zero
    assertEquals(5, ShopScreen.calculateMaxItemBuyQuantity(5, 0, 32, 32, 10, 1, 0, 0));
    // Negative gold clamps to 0
    assertEquals(0, ShopScreen.calculateMaxItemBuyQuantity(5, 0, 32, 32, 10, 1, -100, 50));
    // Huge free slot count * stack size clamps cleanly instead of overflowing int
    assertEquals(Integer.MAX_VALUE, ShopScreen.calculateMaxItemBuyQuantity(0, 0, 0, Integer.MAX_VALUE, 99, 1, Integer.MAX_VALUE, 0));
  }
}
